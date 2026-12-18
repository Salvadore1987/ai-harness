package dev.localllm.harness.adapter.anthropic;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.github.tomakehurst.wiremock.client.ResponseDefinitionBuilder;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.adapter.anthropic.mapper.ModelInfoAnthropicMapper;
import dev.localllm.harness.application.exception.LlmResponseException;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.absent;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnthropicModelCatalogAdapterIT {

  @RegisterExtension
  static WireMockExtension claude = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @Test
  void listModels_OverTwoPages_ReturnsEveryModelWithItsCapabilities() {
    // Arrange
    claude.stubFor(get(urlPathEqualTo("/v1/models"))
        .withQueryParam("after_id", equalTo("claude-opus-5-5"))
        .willReturn(okJson(page(false, model("claude-haiku-4-5", false)))));
    claude.stubFor(get(urlPathEqualTo("/v1/models"))
        .withQueryParam("after_id", absent())
        .willReturn(okJson(page(true, model("claude-opus-5-5", true)))));

    // Act
    List<ModelInfo> models = adapter().listModels();

    // Assert
    assertThat(models).containsExactly(
        new ModelInfo("claude-opus-5-5", "-", "-",
            Set.of(ModelCapability.TOOLS, ModelCapability.THINKING)),
        new ModelInfo("claude-haiku-4-5", "-", "-", Set.of(ModelCapability.TOOLS)));
  }

  @Test
  void findModel_WithKnownModel_ReturnsIt() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-opus-5-5")
        .willReturn(okJson(model("claude-opus-5-5", true))));

    // Act
    Optional<ModelInfo> model = adapter().findModel("claude-opus-5-5");

    // Assert
    assertThat(model).map(ModelInfo::capabilities).hasValueSatisfying(capabilities ->
        assertThat(capabilities).contains(ModelCapability.THINKING, ModelCapability.TOOLS));
  }

  @Test
  void findModel_WithModelWithoutCapabilities_OffersToolsOnly() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-old").willReturn(okJson(
        "{\"type\":\"model\",\"id\":\"claude-old\",\"display_name\":\"Old\","
            + "\"created_at\":\"2025-01-01T00:00:00Z\"}")));

    // Act
    Optional<ModelInfo> model = adapter().findModel("claude-old");

    // Assert
    assertThat(model).map(ModelInfo::capabilities)
        .hasValue(Set.of(ModelCapability.TOOLS));
  }

  @Test
  void findModel_WithUnknownModel_ReturnsEmpty() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-nope").willReturn(error(404, "not_found_error")));

    // Act
    Optional<ModelInfo> model = adapter().findModel("claude-nope");

    // Assert
    assertThat(model).isEmpty();
  }

  @Test
  void listModels_WhenKeyIsRejected_ThrowsProviderUnavailable() {
    // Arrange
    claude.stubFor(get(urlPathEqualTo("/v1/models"))
        .willReturn(error(401, "authentication_error")));

    // Act & Assert
    assertThatThrownBy(() -> adapter().listModels())
        .isInstanceOf(ProviderUnavailableException.class)
        .hasMessageNotContaining(AnthropicTestSupport.API_KEY);
  }

  @Test
  void findModel_WhenApiFails_ThrowsLlmResponseException() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-opus-5-5").willReturn(error(500, "api_error")));

    // Act & Assert
    assertThatThrownBy(() -> adapter().findModel("claude-opus-5-5"))
        .isInstanceOf(LlmResponseException.class)
        .hasMessageContaining("500");
  }

  private static AnthropicModelCatalogAdapter adapter() {
    AnthropicProperties properties = AnthropicTestSupport.properties(claude.baseUrl());
    return new AnthropicModelCatalogAdapter(
        AnthropicTestSupport.client(claude.baseUrl()),
        Mappers.getMapper(ModelInfoAnthropicMapper.class),
        AnthropicTestSupport.translator(properties));
  }

  static String model(String id, boolean thinking) {
    return "{\"type\":\"model\",\"id\":\"" + id + "\",\"display_name\":\"" + id + "\","
        + "\"created_at\":\"2026-01-01T00:00:00Z\",\"max_input_tokens\":1000000,"
        + "\"max_tokens\":128000,\"capabilities\":{\"thinking\":{\"supported\":" + thinking
        + "}}}";
  }

  private static String page(boolean hasMore, String model) {
    String id = model.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");
    return "{\"data\":[" + model + "],\"has_more\":" + hasMore + ",\"first_id\":\"" + id
        + "\",\"last_id\":\"" + id + "\"}";
  }

  static ResponseDefinitionBuilder error(
      int status, String type) {
    return aResponse()
        .withStatus(status)
        .withHeader("Content-Type", "application/json")
        .withBody("{\"type\":\"error\",\"error\":{\"type\":\"" + type
            + "\",\"message\":\"boom\"}}");
  }
}
