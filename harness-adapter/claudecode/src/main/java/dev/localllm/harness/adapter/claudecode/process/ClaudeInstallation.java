package dev.localllm.harness.adapter.claudecode.process;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Finds the {@code claude} program and asks its version (ADR-013, п. 12).
 *
 * <p>A path set for the provider is used as it is. Otherwise the program is looked up in the
 * {@code PATH} of the harness and then in the {@code PATH} of a login shell: the desktop app is
 * not started from a terminal and does not see the {@code PATH} of the user's shell.
 */
public final class ClaudeInstallation {

  /** Name of the program. */
  static final String PROGRAM = "claude";

  private static final Logger log = LoggerFactory.getLogger(ClaudeInstallation.class);

  private static final String DEFAULT_SHELL = "/bin/sh";
  private static final Pattern PATH_SEPARATOR = Pattern.compile(Pattern.quote(File.pathSeparator));

  private final Map<String, String> environment;
  private final Duration timeout;

  /**
   * Creates the lookup.
   *
   * @param environment environment of the harness: {@code PATH}, {@code SHELL}, {@code HOME}
   * @param timeout how long the login shell and {@code claude --version} may take
   */
  public ClaudeInstallation(Map<String, String> environment, Duration timeout) {
    this.environment = Map.copyOf(environment);
    this.timeout = timeout;
  }

  /**
   * Finds the program.
   *
   * @param configured path set for the provider, {@code ~/} for the home directory;
   *     {@code null} to look it up
   * @return the executable; empty if the set path is not executable or no {@code claude} is found
   */
  public Optional<Path> locate(@Nullable String configured) {
    if (configured != null) {
      Path path = expandHome(configured);
      return Files.isExecutable(path) ? Optional.of(path) : Optional.empty();
    }
    Optional<Path> onPath = search(environment.get("PATH"));
    return onPath.isPresent() ? onPath : fromLoginShell();
  }

  /**
   * Runs {@code claude --version}.
   *
   * @param executable the program
   * @return the first line of the output, such as {@code 2.1.353 (Claude Code)}; empty if the
   *     program fails, prints nothing or does not finish in time
   */
  public Optional<String> version(Path executable) {
    return run(List.of(executable.toString(), "--version"))
        .flatMap(output -> output.lines().map(String::strip).filter(line -> !line.isEmpty())
            .findFirst());
  }

  private Path expandHome(String configured) {
    String home = environment.getOrDefault("HOME", System.getProperty("user.home"));
    if (configured.equals("~")) {
      return Path.of(home);
    }
    return configured.startsWith("~/")
        ? Path.of(home, configured.substring(2)) : Path.of(configured);
  }

  private static Optional<Path> search(@Nullable String path) {
    if (path == null || path.isBlank()) {
      return Optional.empty();
    }
    return PATH_SEPARATOR.splitAsStream(path)
        .filter(directory -> !directory.isBlank())
        .map(directory -> Path.of(directory, PROGRAM))
        .filter(candidate -> Files.isExecutable(candidate) && !Files.isDirectory(candidate))
        .findFirst();
  }

  /** Asks the login shell of the user; the last line, since a profile may print before it. */
  private Optional<Path> fromLoginShell() {
    String shell = environment.getOrDefault("SHELL", DEFAULT_SHELL);
    return run(List.of(shell, "-l", "-c", "command -v " + PROGRAM))
        .flatMap(output -> output.lines().map(String::strip).filter(line -> !line.isEmpty())
            .reduce((first, second) -> second))
        .map(Path::of)
        .filter(path -> path.isAbsolute() && Files.isExecutable(path));
  }

  /** Runs a short command and returns its stdout if it exits with 0 in time. */
  private Optional<String> run(List<String> command) {
    try {
      Process process = new ProcessBuilder(command)
          .redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")))
          .redirectError(ProcessBuilder.Redirect.DISCARD)
          .start();
      try (InputStream stdout = process.getInputStream()) {
        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
          process.destroyForcibly();
          log.warn("{} did not finish in {} s", command.getFirst(), timeout.toSeconds());
          return Optional.empty();
        }
        String output = new String(stdout.readAllBytes(), StandardCharsets.UTF_8);
        return process.exitValue() == 0 ? Optional.of(output) : Optional.empty();
      }
    } catch (IOException e) {
      log.debug("{} cannot be run: {}", command.getFirst(), e.getMessage());
      return Optional.empty();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Optional.empty();
    }
  }
}
