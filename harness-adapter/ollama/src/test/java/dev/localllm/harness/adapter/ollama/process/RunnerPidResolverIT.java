package dev.localllm.harness.adapter.ollama.process;

import java.util.List;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.ai.ollama.api.OllamaApi;

import dev.localllm.harness.adapter.ollama.fixture.OllamaTestProperties;

import static com.github.tomakehurst.wiremock.client.WireMock.notFound;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class RunnerPidResolverIT {

  private static final String WEIGHTS = "/models/blobs/sha256-" + "a".repeat(64);
  private static final RunnerProcess GGUF = new RunnerProcess(65306L, WEIGHTS);
  private static final RunnerProcess MLX = new RunnerProcess(63490L, "qwen3.5:27b");

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private final RunnerProcessScanner scanner = mock(RunnerProcessScanner.class);

  @Test
  void resolve_WhenRunnerHasModelTag_ReturnsItsPid() {
    // Act
    Long pid = resolver(ollama.baseUrl()).resolve("qwen3.5:27b", List.of(GGUF, MLX));

    // Assert
    assertThat(pid).isEqualTo(63490L);
  }

  @Test
  void resolve_WhenRunnerHasWeightsPath_MatchesItThroughTheModelfile() {
    // Arrange
    ollama.stubFor(post("/api/show").willReturn(okJson(
        "{\"modelfile\":\"# FROM bge-m3:latest\\n\\nFROM " + WEIGHTS
            + "\\nTEMPLATE {{ .Prompt }}\\n\"}")));

    // Act
    Long pid = resolver(ollama.baseUrl()).resolve("bge-m3:latest", List.of(GGUF, MLX));

    // Assert
    assertThat(pid).isEqualTo(65306L);
  }

  @Test
  void resolve_WhenSeveralRunnersMatch_ReturnsNull() {
    // Act
    Long pid = resolver(ollama.baseUrl())
        .resolve("qwen3.5:27b", List.of(MLX, new RunnerProcess(7L, "qwen3.5:27b")));

    // Assert
    assertThat(pid).isNull();
  }

  @Test
  void resolve_WhenModelfileIsUnavailable_ReturnsNull() {
    // Arrange
    ollama.stubFor(post("/api/show").willReturn(notFound()));

    // Act
    Long pid = resolver(ollama.baseUrl()).resolve("bge-m3:latest", List.of(GGUF));

    // Assert
    assertThat(pid).isNull();
  }

  @Test
  void runners_WhenServerIsLocal_ReturnsScannedProcesses() {
    // Arrange
    when(scanner.scan()).thenReturn(List.of(MLX));

    // Act
    List<RunnerProcess> runners = resolver("http://127.0.0.1:11434").runners();

    // Assert
    assertThat(runners).containsExactly(MLX);
  }

  @Test
  void runners_WhenServerIsRemote_IgnoresLocalProcesses() {
    // Act
    List<RunnerProcess> runners = resolver("http://gpu-box:11434").runners();

    // Assert
    assertThat(runners).isEmpty();
    verifyNoInteractions(scanner);
  }

  private RunnerPidResolver resolver(String baseUrl) {
    return new RunnerPidResolver(scanner, OllamaApi.builder().baseUrl(baseUrl).build(),
        OllamaTestProperties.create(baseUrl));
  }
}
