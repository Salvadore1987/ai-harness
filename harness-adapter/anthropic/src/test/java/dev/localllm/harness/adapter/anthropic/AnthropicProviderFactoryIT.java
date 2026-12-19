package dev.localllm.harness.adapter.anthropic;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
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

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnthropicProviderFactoryIT {

  private static final ProviderId CLAUDE_WORK = new ProviderId("claude-work");
  private static final String WORK_KEY = "sk-ant-work-1234wxyz";

  @RegisterExtension
  static WireMockExtension claude = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @Test
  void environmentProvider_WithApiKey_IsAnthropicWithTheKeyOfTheSettings() {
    // Arrange
    AnthropicProviderFactory factory =
        AnthropicTestSupport.factory(AnthropicTestSupport.properties(claude.baseUrl()));

    // Act
    Optional<ProviderDefinition> provider = factory.environmentProvider();

    // Assert
    assertThat(provider).hasValue(new ProviderDefinition(ProviderId.ANTHROPIC, "Claude API",
        ProviderKind.ANTHROPIC, null, URI.create(claude.baseUrl()), AnthropicTestSupport.MODEL,
        List.of(), Map.of(), null, Map.of(), ProviderSource.ENVIRONMENT, null));
    assertThat(factory.environmentSecret()).hasValueSatisfying(
        secret -> assertThat(secret.reveal()).isEqualTo(AnthropicTestSupport.API_KEY));
  }

  @Test
  void environmentProvider_WithoutApiKey_IsAbsent() {
    // Arrange
    AnthropicProviderFactory factory = AnthropicTestSupport.factory(new AnthropicProperties("",
        claude.baseUrl(), AnthropicTestSupport.MODEL, 64_000, AnthropicProperties.Effort.HIGH,
        AnthropicTestSupport.FALLBACK_CONTEXT_LENGTH));

    // Act & Assert
    assertThat(factory.environmentProvider()).isEmpty();
    assertThat(factory.environmentSecret()).isEmpty();
  }

  @Test
  void presets_OfTheModule_OfferTheClaudeApiWithARequiredKey() {
    // Arrange
    AnthropicProviderFactory factory =
        AnthropicTestSupport.factory(AnthropicTestSupport.properties(claude.baseUrl()));

    // Act
    List<ProviderPreset> presets = factory.presets();

    // Assert
    assertThat(presets).singleElement().satisfies(preset -> {
      assertThat(preset.id()).isEqualTo(AnthropicProviderFactory.PRESET);
      assertThat(preset.kind()).isEqualTo(ProviderKind.ANTHROPIC);
      assertThat(preset.baseUrl()).isEqualTo(URI.create("https://api.anthropic.com"));
      assertThat(preset.keyRequired()).isTrue();
      assertThat(preset.keysPage())
          .isEqualTo(URI.create("https://platform.claude.com/keys/api-keys"));
      assertThat(preset.models()).extracting(ProviderModel::name)
          .startsWith(preset.defaultModel())
          .contains("claude-sonnet-5-5", "claude-haiku-5-5");
    });
  }

  @Test
  void create_StoredProvider_SendsItsKeyAndHeadersAndNamesItInErrors() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-opus-5-5")
        .willReturn(okJson(AnthropicModelCatalogAdapterIT.model("claude-opus-5-5", true))));
    LlmProviderAdapters provider = create(Optional.of(Secret.of(WORK_KEY)));

    // Act
    Optional<ModelInfo> model = provider.findModel("claude-opus-5-5");

    // Assert
    assertThat(provider.provider()).isEqualTo(CLAUDE_WORK);
    assertThat(provider.displayName()).isEqualTo("Claude at work");
    assertThat(provider.defaultModel()).isEqualTo("claude-opus-5-5");
    assertThat(provider.isAvailable()).isTrue();
    assertThat(model).isPresent();
    claude.verify(getRequestedFor(urlEqualTo("/v1/models/claude-opus-5-5"))
        .withHeader("Authorization", equalTo("Bearer " + WORK_KEY))
        .withHeader("X-Team", equalTo("research")));
    provider.close();
  }

  @Test
  void create_ModelUnknownToTheApi_TakesTheConfiguredWindowAndNamesTheProviderInErrors() {
    // Arrange
    claude.stubFor(get("/v1/models/claude-gone")
        .willReturn(AnthropicModelCatalogAdapterIT.error(404, "not_found_error")));
    claude.stubFor(post("/v1/messages")
        .willReturn(AnthropicModelCatalogAdapterIT.error(404, "not_found_error")));
    LlmProviderAdapters provider = create(Optional.of(Secret.of(WORK_KEY)));
    ChatRequest request = new ChatRequest(CLAUDE_WORK, "claude-gone",
        List.of(new ChatMessage(Role.USER, "hi")), false);

    // Act
    int contextLength = provider.contextLength("claude-gone");

    // Assert
    assertThat(contextLength).isEqualTo(300_000);
    assertThat(provider.findModel("claude-gone")).isEmpty();
    assertThatThrownBy(() -> provider.stream(request, chunk -> { }))
        .isInstanceOfSatisfying(ModelNotFoundException.class,
            error -> assertThat(error.getProvider()).isEqualTo(CLAUDE_WORK));
  }

  @Test
  void create_WithoutKey_IsUnavailable() {
    // Arrange & Act
    LlmProviderAdapters provider = create(Optional.empty());

    // Assert
    assertThat(provider.isAvailable()).isFalse();
  }

  @Test
  void create_ProviderOfAnotherKind_IsRefused() {
    // Arrange
    AnthropicProviderFactory factory =
        AnthropicTestSupport.factory(AnthropicTestSupport.properties(claude.baseUrl()));
    ProviderDefinition ollama = new ProviderDefinition(ProviderId.OLLAMA, "Ollama",
        ProviderKind.OLLAMA, null, URI.create("http://localhost:11434"), "qwen3.5:27b",
        List.of(), Map.of(), null, Map.of(), ProviderSource.ENVIRONMENT, null);

    // Act & Assert
    assertThatThrownBy(() -> factory.create(ollama, Optional.empty()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("ollama");
  }

  private static LlmProviderAdapters create(Optional<Secret> key) {
    AnthropicProviderFactory factory =
        AnthropicTestSupport.factory(AnthropicTestSupport.properties("http://localhost:1"));
    return factory.create(new ProviderDefinition(CLAUDE_WORK, "Claude at work",
        ProviderKind.ANTHROPIC, AnthropicProviderFactory.PRESET, URI.create(claude.baseUrl()),
        "claude-opus-5-5", List.of(new ProviderModel("claude-gone", 300_000, false)),
        Map.of("X-Team", "research"), null, Map.of(), ProviderSource.STORED, null), key);
  }
}
