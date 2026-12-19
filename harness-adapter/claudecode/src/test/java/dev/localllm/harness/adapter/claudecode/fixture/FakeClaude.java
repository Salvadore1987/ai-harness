package dev.localllm.harness.adapter.claudecode.fixture;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A fake {@code claude} program in a directory: a shell script that prints a prepared segment
 * after each line of its stdin and records its arguments, environment and stdin there.
 */
public final class FakeClaude {

  /** Variable that tells the script its directory. */
  public static final String DIRECTORY_VARIABLE = "FAKE_CLAUDE_DIR";

  private final Path directory;
  private final Path executable;
  private int segments;

  private FakeClaude(Path directory, Path executable) {
    this.directory = directory;
    this.executable = executable;
  }

  /**
   * Writes the script into a directory. The script reads its directory from
   * {@link #DIRECTORY_VARIABLE}, so the tests start it through a wrapper that sets it.
   *
   * @param directory empty directory
   * @return the fake
   */
  public static FakeClaude in(Path directory) {
    try (InputStream script = FakeClaude.class.getResourceAsStream("/fake-claude.sh")) {
      if (script == null) {
        throw new IllegalStateException("No fake-claude.sh");
      }
      Path inner = directory.resolve("fake-claude.sh");
      Files.write(inner, script.readAllBytes());
      Files.setPosixFilePermissions(inner, PosixFilePermissions.fromString("rwx------"));
      Path wrapper = directory.resolve("claude");
      Files.writeString(wrapper, "#!/bin/sh\n" + DIRECTORY_VARIABLE + "='" + directory
          + "' exec '" + inner + "' \"$@\"\n", StandardCharsets.UTF_8);
      Files.setPosixFilePermissions(wrapper, PosixFilePermissions.fromString("rwx------"));
      return new FakeClaude(directory, wrapper);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /**
   * Path of the program.
   *
   * @return executable
   */
  public Path executable() {
    return executable;
  }

  /**
   * Prints a segment after the next line of stdin.
   *
   * @param segment lines to print; empty to print nothing
   * @return this fake
   */
  public FakeClaude then(String segment) {
    segments++;
    write(segments + ".jsonl", segment.isEmpty() ? "" : segment + "\n");
    return this;
  }

  /**
   * Prints segments after the next lines of stdin.
   *
   * @param list segments in order
   * @return this fake
   */
  public FakeClaude then(List<String> list) {
    list.forEach(this::then);
    return this;
  }

  /**
   * Prints a segment and stderr after the next line of stdin, then exits.
   *
   * @param segment lines to print
   * @param stderr text for stderr
   * @param exitCode exit code
   * @return this fake
   */
  public FakeClaude thenExit(String segment, String stderr, int exitCode) {
    then(segment);
    write(segments + ".stderr", stderr + "\n");
    write(segments + ".exit", Integer.toString(exitCode));
    return this;
  }

  /**
   * Arguments of every start, oldest first.
   *
   * @return argument lists
   */
  public List<List<String>> starts() {
    List<List<String>> starts = new ArrayList<>();
    for (String block : read("args").split("(^|\n)---\n")) {
      if (!block.isEmpty()) {
        starts.add(Arrays.asList(block.split("\n")));
      }
    }
    return starts;
  }

  /**
   * Lines written to stdin across all starts.
   *
   * @return lines
   */
  public List<String> stdin() {
    return read("stdin").lines().toList();
  }

  /**
   * Environment of the last start.
   *
   * @return lines {@code NAME=value}
   */
  public List<String> environment() {
    return read("env").lines().toList();
  }

  /**
   * Working directory of the last start.
   *
   * @return directory
   */
  public String workingDirectory() {
    return read("cwd").strip();
  }

  private void write(String file, String content) {
    try {
      Files.writeString(directory.resolve(file), content, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private String read(String file) {
    try {
      Path path = directory.resolve(file);
      return Files.exists(path) ? Files.readString(path, StandardCharsets.UTF_8) : "";
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
