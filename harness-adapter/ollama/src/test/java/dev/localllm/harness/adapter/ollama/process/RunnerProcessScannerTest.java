package dev.localllm.harness.adapter.ollama.process;

import java.util.Optional;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RunnerProcessScannerTest {

  private static final String RESOURCES = "/Applications/Ollama.app/Contents/Resources/";

  @Test
  void parse_OllamaRunner_ReturnsModelTag() {
    // Act
    Optional<RunnerProcess> runner = RunnerProcessScanner.parse(63490L, RESOURCES + "ollama",
        "runner", "--model", "qwen3.5:27b", "--port", "49880");

    // Assert
    assertThat(runner).contains(new RunnerProcess(63490L, "qwen3.5:27b"));
  }

  @Test
  void parse_LlamaServer_ReturnsWeightsPath() {
    // Act
    Optional<RunnerProcess> runner = RunnerProcessScanner.parse(65306L,
        RESOURCES + "llama-server", "--model", "/models/blobs/sha256-abc", "--port", "51650");

    // Assert
    assertThat(runner).contains(new RunnerProcess(65306L, "/models/blobs/sha256-abc"));
  }

  @Test
  void parse_OllamaServerOrOptionWithoutValue_ReturnsEmpty() {
    // Act
    Optional<RunnerProcess> server = RunnerProcessScanner.parse(1L, "ollama", "serve");
    Optional<RunnerProcess> noValue =
        RunnerProcessScanner.parse(2L, "ollama", "runner", "--model");

    // Assert
    assertThat(server).isEmpty();
    assertThat(noValue).isEmpty();
  }

  @Test
  void parse_OtherProgramWithModelOption_ReturnsEmpty() {
    // Act
    Optional<RunnerProcess> runner =
        RunnerProcessScanner.parse(1L, "/usr/bin/harness", "--model", "qwen3.5:27b");

    // Assert
    assertThat(runner).isEmpty();
  }

  @Test
  void scan_ReadsTheProcessesOfThisMachine() {
    // Act & Assert: the result depends on the machine, only the scan itself is checked
    assertThat(new RunnerProcessScanner().scan()).doesNotContainNull();
  }
}
