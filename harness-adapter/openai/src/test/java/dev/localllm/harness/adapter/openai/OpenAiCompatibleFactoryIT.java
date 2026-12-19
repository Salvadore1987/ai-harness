package dev.localllm.harness.adapter.openai;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAiCompatibleFactoryIT {

  @RegisterExtension
  static WireMockExtension api = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  private static final String MODELS = "{\"object\":\"list\",\"data\":["
      + "{\"id\":\"grok-5\",\"object\":\"model\",\"context_length\":2000000}]}";

  @Test
  void presetsAndEnvironment_OfferTheCatalogEndingWithTheCustomPresetAndNoEnvironmentProvider() {
    // Arrange
    OpenAiCompatibleFactory factory = OpenAiTestSupport.factory();

    // Act
    List<ProviderPreset> presets = factory.presets();

    // Assert
    assertThat(factory.kind()).isEqualTo(ProviderKind.OPENAI_COMPATIBLE);
    assertThat(presets).extracting(ProviderPreset::id).containsExactly("openai", "gemini", "grok",
        "kimi", "deepseek", "mistral", "openrouter", "groq",
        OpenAiCompatibleFactory.CUSTOM_PRESET);
    assertThat(presets).last().satisfies(preset -> {
      assertThat(preset.id()).isEqualTo(OpenAiCompatibleFactory.CUSTOM_PRESET);
      assertThat(preset.baseUrl()).isNull();
      assertThat(preset.defaultModel()).isNull();
      assertThat(preset.keyRequired()).isFalse();
    });
    assertThat(factory.environmentProvider()).isEmpty();
    assertThat(factory.environmentSecret()).isEmpty();
  }

  @Test
  void create_WithKeyAndHeaders_SendsThemAndReadsTheWindowOfTheApi() {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(okJson(MODELS)));
    ProviderDefinition definition = OpenAiTestSupport.definition(api.baseUrl() + "/v1",
        List.of(), Map.of("X-Team", "core"));

    // Act
    int window;
    List<ModelInfo> models;
    try (LlmProviderAdapters provider = OpenAiTestSupport.factory()
        .create(definition, Optional.of(Secret.of(OpenAiTestSupport.API_KEY)))) {
      models = provider.listModels();
      window = provider.contextLength("grok-5");
      assertThat(provider.provider()).isEqualTo(OpenAiTestSupport.PROVIDER);
      assertThat(provider.kind()).isEqualTo(ProviderKind.OPENAI_COMPATIBLE);
      assertThat(provider.displayName()).isEqualTo("Grok (work)");
      assertThat(provider.defaultModel()).isEqualTo(OpenAiTestSupport.MODEL);
      assertThat(provider.isAvailable()).isTrue();
    }

    // Assert
    assertThat(models).extracting(ModelInfo::name).containsExactly("grok-5");
    assertThat(window).isEqualTo(2_000_000);
    api.verify(getRequestedFor(urlEqualTo("/v1/models"))
        .withHeader("Authorization", equalTo("Bearer " + OpenAiTestSupport.API_KEY))
        .withHeader("X-Team", equalTo("core")));
  }

  @Test
  void create_WithoutKeyForCustomPreset_IsAvailable() {
    // Arrange
    ProviderDefinition definition =
        OpenAiTestSupport.definition(api.baseUrl() + "/v1", List.of(), Map.of());

    // Act
    try (LlmProviderAdapters provider =
        OpenAiTestSupport.factory().create(definition, Optional.empty())) {

      // Assert
      assertThat(provider.isAvailable()).isTrue();
    }
  }

  @Test
  void create_WithUnknownPreset_NeedsAKey() {
    // Arrange
    ProviderDefinition definition = new ProviderDefinition(ProviderId.of("future"), "Future",
        ProviderKind.OPENAI_COMPATIBLE, "from-a-newer-version", URI.create(api.baseUrl()),
        "m", List.of(), Map.of(), null, Map.of(), ProviderSource.STORED, null);

    // Act
    try (LlmProviderAdapters provider =
        OpenAiTestSupport.factory().create(definition, Optional.empty())) {

      // Assert
      assertThat(provider.isAvailable()).isFalse();
    }
  }

  @Test
  void create_WithOwnFallbackWindow_UsesItForUnknownModels() {
    // Arrange
    api.stubFor(get("/v1/models").willReturn(aResponse().withStatus(404)));
    ProviderDefinition base =
        OpenAiTestSupport.definition(api.baseUrl() + "/v1", List.of(), Map.of());
    ProviderDefinition definition = new ProviderDefinition(base.provider(), base.displayName(),
        base.kind(), base.preset(), base.baseUrl(), base.defaultModel(),
        List.of(new ProviderModel("known", 32_768, false)), base.headers(), 131_072,
        Map.of(), base.source(), null);

    // Act
    try (LlmProviderAdapters provider =
        OpenAiTestSupport.factory().create(definition, Optional.empty())) {

      // Assert
      assertThat(provider.contextLength("known")).isEqualTo(32_768);
      assertThat(provider.contextLength("unknown")).isEqualTo(131_072);
    }
  }

  @Test
  void create_WhenModelIsUnknown_NamesTheProvider() {
    // Arrange
    api.stubFor(post("/v1/chat/completions").willReturn(aResponse().withStatus(404)
        .withHeader("Content-Type", "application/json")
        .withBody("{\"error\":{\"message\":\"The model `grok-5` does not exist\","
            + "\"code\":\"model_not_found\"}}")));
    ProviderDefinition definition =
        OpenAiTestSupport.definition(api.baseUrl() + "/v1", List.of(), Map.of());

    // Act & Assert
    try (LlmProviderAdapters provider = OpenAiTestSupport.factory()
        .create(definition, Optional.of(Secret.of(OpenAiTestSupport.API_KEY)))) {
      assertThatThrownBy(() -> provider.stream(new ChatRequest(OpenAiTestSupport.PROVIDER,
          OpenAiTestSupport.MODEL, List.of(new ChatMessage(Role.USER, "hi")), false),
          chunk -> { }))
          .isInstanceOfSatisfying(ModelNotFoundException.class,
              error -> assertThat(error.getProvider()).isEqualTo(OpenAiTestSupport.PROVIDER));
    }
  }

  @Test
  void create_ForAnotherKind_IsRefused() {
    // Arrange
    ProviderDefinition definition = new ProviderDefinition(ProviderId.OLLAMA, "Ollama",
        ProviderKind.OLLAMA, null, URI.create(api.baseUrl()), "qwen", List.of(), Map.of(), null,
        Map.of(), ProviderSource.ENVIRONMENT, null);

    // Act & Assert
    assertThatThrownBy(() -> OpenAiTestSupport.factory().create(definition, Optional.empty()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("ollama");
  }
}
