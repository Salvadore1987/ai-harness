package dev.localllm.harness.adapter.ollama;

import java.util.List;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.client.RestClient;

import dev.localllm.harness.adapter.ollama.fixture.OllamaTestProperties;
import dev.localllm.harness.application.model.ProviderModel;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

class OllamaContextBudgetAdapterIT {

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @Test
  void contextLength_WhenModelIsLoaded_ReturnsItsLoadedWindow() {
    // Arrange
    ollama.stubFor(get("/api/ps").willReturn(okJson("""
        {"models":[{"name":"qwen3.5:27b","context_length":32768,"runner":"mlx"}]}""")));

    // Act
    int contextLength = adapter(ollama.baseUrl()).contextLength("qwen3.5:27b");

    // Assert
    assertThat(contextLength).isEqualTo(32768);
  }

  @Test
  void contextLength_WhenModelIsNotLoaded_ReturnsConfiguredWindow() {
    // Arrange
    ollama.stubFor(get("/api/ps").willReturn(okJson("{\"models\":[]}")));

    // Act
    int contextLength = adapter(ollama.baseUrl()).contextLength("qwen3.5:27b");

    // Assert
    assertThat(contextLength).isEqualTo(OllamaTestProperties.NUM_CTX);
  }

  @Test
  void contextLength_WhenServerDown_ReturnsConfiguredWindow() {
    // Act
    int contextLength = adapter("http://localhost:1").contextLength("qwen3.5:27b");

    // Assert
    assertThat(contextLength).isEqualTo(OllamaTestProperties.NUM_CTX);
  }

  @Test
  void contextLength_WhenModelIsNotLoaded_UsesTheWindowConfiguredForTheModel() {
    // Arrange
    ollama.stubFor(get("/api/ps").willReturn(okJson("{\"models\":[]}")));
    OllamaContextBudgetAdapter adapter = new OllamaContextBudgetAdapter(
        new OllamaPsClient(RestClient.builder(), ollama.baseUrl()),
        List.of(new ProviderModel("qwen3.5:27b", 131_072, true)), OllamaTestProperties.NUM_CTX);

    // Act
    int configured = adapter.contextLength("qwen3.5:27b");
    int other = adapter.contextLength("llama3:8b");

    // Assert
    assertThat(configured).isEqualTo(131_072);
    assertThat(other).isEqualTo(OllamaTestProperties.NUM_CTX);
  }

  private static OllamaContextBudgetAdapter adapter(String baseUrl) {
    return new OllamaContextBudgetAdapter(new OllamaPsClient(RestClient.builder(), baseUrl),
        List.of(), OllamaTestProperties.NUM_CTX);
  }
}
