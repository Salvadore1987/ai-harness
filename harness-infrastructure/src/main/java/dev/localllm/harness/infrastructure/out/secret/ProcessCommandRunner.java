package dev.localllm.harness.infrastructure.out.secret;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * Runs commands as child processes.
 */
public class ProcessCommandRunner implements CommandRunner {

  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  @Override
  public Result run(List<String> command, String input) {
    String program = command.getFirst();
    Process process;
    try {
      process = new ProcessBuilder(command).start();
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot start " + program + ": " + e.getMessage(), e);
    }
    try {
      return communicate(process, program, input);
    } catch (IOException e) {
      throw new UncheckedIOException(program + " failed: " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      process.destroyForcibly();
      throw new IllegalStateException(program + " was interrupted", e);
    } catch (ExecutionException e) {
      throw new IllegalStateException(program + " failed: " + e.getMessage(), e);
    }
  }

  private static Result communicate(Process process, String program, String input)
      throws IOException, InterruptedException, ExecutionException {
    CompletableFuture<String> error = CompletableFuture.supplyAsync(
        () -> readAll(process.errorReader(StandardCharsets.UTF_8)));
    try (OutputStream stdin = process.getOutputStream()) {
      stdin.write(input.getBytes(StandardCharsets.UTF_8));
    }
    String output = readAll(process.inputReader(StandardCharsets.UTF_8));
    if (!process.waitFor(TIMEOUT.toSeconds(), TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException(program + " did not finish in " + TIMEOUT);
    }
    return new Result(process.exitValue(), output, error.get());
  }

  private static String readAll(BufferedReader reader) {
    try (reader) {
      StringBuilder text = new StringBuilder();
      char[] buffer = new char[1024];
      for (int read = reader.read(buffer); read >= 0; read = reader.read(buffer)) {
        text.append(buffer, 0, read);
      }
      return text.toString();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
