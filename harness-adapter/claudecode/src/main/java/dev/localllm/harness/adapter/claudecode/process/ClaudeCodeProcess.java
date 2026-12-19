package dev.localllm.harness.adapter.claudecode.process;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.localllm.harness.adapter.claudecode.protocol.StreamEvent;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonReader;

/**
 * A running {@code claude} process in stream-json mode.
 *
 * <p>The system prompt and the MCP configuration, which carries the token, go to files in a
 * private temporary directory ({@code 0700}, files {@code 0600}), deleted when the process is
 * closed. stdout is read by its own thread into a queue of events; stderr goes to the log, and its
 * last lines are kept for error messages. Raw stdout lines are never logged: the answer to
 * {@code mcp_status} repeats the headers of the server.
 */
public final class ClaudeCodeProcess implements AutoCloseable {

  private static final Logger log = LoggerFactory.getLogger(ClaudeCodeProcess.class);

  private static final int STDERR_LINES = 20;
  private static final Duration EXIT_WAIT = Duration.ofSeconds(3);
  private static final boolean POSIX =
      FileSystems.getDefault().supportedFileAttributeViews().contains("posix");

  private final Process process;
  private final Path directory;
  private final BufferedWriter stdin;
  private final BlockingQueue<StreamEvent> events = new LinkedBlockingQueue<>();
  private final Deque<String> stderrTail = new ArrayDeque<>();
  private final Thread stderrReader;

  private ClaudeCodeProcess(Process process, Path directory, StreamJsonReader reader) {
    this.process = process;
    this.directory = directory;
    this.stdin = new BufferedWriter(
        new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
    Thread.ofVirtual().name("claude-stdout-" + process.pid())
        .start(() -> readLines(process.getInputStream(), line -> events.add(reader.read(line)),
            () -> events.add(new StreamEvent.EndOfStream())));
    this.stderrReader = Thread.ofVirtual().name("claude-stderr-" + process.pid())
        .start(() -> readLines(process.getErrorStream(), this::stderrLine, () -> { }));
  }

  /**
   * Starts a process.
   *
   * @param spec what to start
   * @param reader reads the stdout lines
   * @return the running process
   * @throws UncheckedIOException if the files cannot be written or the program cannot be run
   */
  public static ClaudeCodeProcess start(LaunchSpec spec, StreamJsonReader reader) {
    Path directory = null;
    try {
      directory = POSIX
          ? Files.createTempDirectory("harness-claude-",
              PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
          : Files.createTempDirectory("harness-claude-");
      Path systemPrompt = privateFile(directory.resolve("system-prompt.md"), spec.systemPrompt());
      String mcpConfig = spec.mcpConfig();
      Path mcpConfigFile = mcpConfig == null
          ? null : privateFile(directory.resolve("mcp.json"), mcpConfig);
      ProcessBuilder builder = new ProcessBuilder(
          ClaudeCodeCommand.arguments(spec, systemPrompt, mcpConfigFile))
          .directory(spec.workingDirectory().toFile());
      ClaudeCodeCommand.environment(spec, builder.environment());
      Process process = builder.start();
      log.debug("Started claude (pid {}): {}", process.pid(), spec);
      return new ClaudeCodeProcess(process, directory, reader);
    } catch (IOException e) {
      deleteQuietly(directory);
      throw new UncheckedIOException("claude cannot be started: " + e.getMessage(), e);
    }
  }

  /**
   * Writes one line to stdin.
   *
   * @param line JSON line without the line break
   * @throws UncheckedIOException if the process no longer reads its stdin
   */
  public synchronized void send(String line) {
    try {
      stdin.write(line);
      stdin.write('\n');
      stdin.flush();
    } catch (IOException e) {
      throw new UncheckedIOException("claude no longer accepts input", e);
    }
  }

  /**
   * Waits for the next event.
   *
   * @param timeout longest wait
   * @return the event, {@code null} if none came in time
   * @throws InterruptedException if the waiting thread is interrupted
   */
  public @Nullable StreamEvent next(Duration timeout) throws InterruptedException {
    return events.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
  }

  /**
   * Waits for the next event without a limit.
   *
   * @return the event
   * @throws InterruptedException if the waiting thread is interrupted
   */
  public StreamEvent next() throws InterruptedException {
    return events.take();
  }

  /**
   * Whether the process is still running.
   *
   * @return liveness
   */
  public boolean isAlive() {
    return process.isAlive();
  }

  /**
   * The last lines the process wrote to stderr, for error messages. When the process has closed
   * its stdout, waits briefly for it to exit, so that its last words are read.
   *
   * @return lines joined with line breaks, empty if there were none
   */
  public String stderrTail() {
    try {
      if (process.waitFor(EXIT_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        stderrReader.join(EXIT_WAIT);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    synchronized (stderrTail) {
      return String.join("\n", stderrTail);
    }
  }

  /**
   * Closes stdin, which ends the process normally, waits briefly, then destroys it, and deletes
   * the private files.
   */
  @Override
  public void close() {
    try {
      stdin.close();
    } catch (IOException e) {
      log.debug("stdin of claude (pid {}) could not be closed", process.pid(), e);
    }
    try {
      if (!process.waitFor(EXIT_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
        process.destroy();
        if (!process.waitFor(EXIT_WAIT.toMillis(), TimeUnit.MILLISECONDS)) {
          process.destroyForcibly();
        }
      }
    } catch (InterruptedException e) {
      process.destroyForcibly();
      Thread.currentThread().interrupt();
    } finally {
      deleteQuietly(directory);
    }
  }

  private void stderrLine(String line) {
    log.info("claude: {}", line);
    synchronized (stderrTail) {
      stderrTail.addLast(line);
      if (stderrTail.size() > STDERR_LINES) {
        stderrTail.removeFirst();
      }
    }
  }

  private static void readLines(InputStream stream, Consumer<String> consumer, Runnable atEnd) {
    try (BufferedReader reader =
        new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
      String line;
      while ((line = reader.readLine()) != null) {
        if (!line.isBlank()) {
          consumer.accept(line);
        }
      }
    } catch (IOException e) {
      log.debug("A stream of claude ended with an error", e);
    } finally {
      atEnd.run();
    }
  }

  private static Path privateFile(Path file, String content) throws IOException {
    if (POSIX) {
      Files.createFile(file,
          PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
    }
    Files.writeString(file, content, StandardCharsets.UTF_8);
    return file;
  }

  private static void deleteQuietly(@Nullable Path directory) {
    if (directory == null) {
      return;
    }
    try (Stream<Path> paths = Files.walk(directory)) {
      List<Path> all = paths.sorted(Comparator.reverseOrder()).toList();
      for (Path path : all) {
        Files.deleteIfExists(path);
      }
    } catch (IOException e) {
      log.warn("Private files of claude in {} could not be deleted", directory, e);
    }
  }
}
