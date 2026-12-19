package dev.localllm.harness.adapter.anthropic;

import java.util.List;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import dev.localllm.harness.application.model.ProviderModel;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

class AnthropicContextBudgetAdapterIT {

  @RegisterExtension
  static WireMockExtension claude = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @Test
  void contextLength_AskedTwice_ReadsMaxInputTokensOnce() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-opus-5-5").willReturn(
        okJson(AnthropicModelCatalogAdapterIT.model("claude-opus-5-5", true))));
    AnthropicContextBudgetAdapter adapter = adapter();

    // Act
    int first = adapter.contextLength("claude-opus-5-5");
    int second = adapter.contextLength("claude-opus-5-5");

    // Assert
    assertThat(first).isEqualTo(1_000_000);
    assertThat(second).isEqualTo(1_000_000);
    claude.verify(1, getRequestedFor(urlEqualTo("/v1/models/claude-opus-5-5")));
  }

  @Test
  void contextLength_WithoutMaxInputTokens_UsesTheFallback() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-old").willReturn(okJson(
        "{\"type\":\"model\",\"id\":\"claude-old\",\"display_name\":\"Old\","
            + "\"created_at\":\"2025-01-01T00:00:00Z\"}")));

    // Act
    int length = adapter().contextLength("claude-old");

    // Assert
    assertThat(length).isEqualTo(AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH);
  }

  @Test
  void contextLength_WhenApiFails_UsesTheFallbackAndAsksAgainNextTime() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-opus-5-5")
        .willReturn(AnthropicModelCatalogAdapterIT.error(500, "api_error")));
    AnthropicContextBudgetAdapter adapter = adapter();

    // Act
    int first = adapter.contextLength("claude-opus-5-5");
    int second = adapter.contextLength("claude-opus-5-5");

    // Assert
    assertThat(first).isEqualTo(AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH);
    assertThat(second).isEqualTo(AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH);
    claude.verify(2, getRequestedFor(urlEqualTo("/v1/models/claude-opus-5-5")));
  }

  @Test
  void contextLength_WithoutMaxInputTokens_UsesTheWindowConfiguredForTheModel() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-old").willReturn(okJson(
        "{\"type\":\"model\",\"id\":\"claude-old\",\"display_name\":\"Old\","
            + "\"created_at\":\"2025-01-01T00:00:00Z\"}")));
    AnthropicContextBudgetAdapter adapter = new AnthropicContextBudgetAdapter(
        AnthropicTestSupport.client(claude.baseUrl()),
        List.of(new ProviderModel("claude-old", 200_000, false)),
        AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH);

    // Act
    int length = adapter.contextLength("claude-old");

    // Assert
    assertThat(length).isEqualTo(200_000);
  }

  private static AnthropicContextBudgetAdapter adapter() {
    return new AnthropicContextBudgetAdapter(AnthropicTestSupport.client(claude.baseUrl()),
        List.of(), AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH);
  }
}
