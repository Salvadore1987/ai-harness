package dev.localllm.harness.adapter.ollama;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

import dev.localllm.harness.adapter.ollama.fixture.OllamaTestSupport;
import dev.localllm.harness.application.exception.LlmUnavailableException;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OllamaProviderFactoryIT {

  private static final ProviderId GPU_BOX = new ProviderId("gpu-box");
  private static final String PROXY_KEY = "proxy-key-1234abcd";

  @RegisterExtension
  static WireMockExtension ollama = WireMockExtension.newInstance()
      .options(wireMockConfig().dynamicPort())
      .build();

  @Test
  void environmentProvider_Always_IsOllamaWithTheAddressAndModelOfTheSettings() {
    // Arrange
    OllamaProviderFactory factory = OllamaTestSupport.factory(ollama.baseUrl());

    // Act
    Optional<ProviderDefinition> provider = factory.environmentProvider();

    // Assert
    assertThat(provider).hasValue(OllamaTestSupport.definition(ollama.baseUrl()));
    assertThat(factory.environmentSecret()).isEmpty();
  }

  @Test
  void presets_OfTheModule_OfferAServerWithoutKeyWhoseModelTheUserEnters() {
    // Arrange
    OllamaProviderFactory factory = OllamaTestSupport.factory(ollama.baseUrl());

    // Act
    List<ProviderPreset> presets = factory.presets();

    // Assert
    assertThat(presets).singleElement().satisfies(preset -> {
      assertThat(preset.id()).isEqualTo(OllamaProviderFactory.PRESET);
      assertThat(preset.kind()).isEqualTo(ProviderKind.OLLAMA);
      assertThat(preset.keyRequired()).isFalse();
      assertThat(preset.defaultModel()).isNull();
    });
  }

  @Test
  void create_ServerWithKeyAndHeaders_SendsThemToEveryEndpoint() {
    // Arrange
    ollama.stubFor(post("/api/show").willReturn(okJson("{\"capabilities\":[\"completion\"]}")));
    ollama.stubFor(get("/api/ps").willReturn(okJson("{\"models\":[]}")));
    LlmProviderAdapters provider =
        create(ollama.baseUrl() + "/", Optional.of(Secret.of(PROXY_KEY)));

    // Act
    boolean found = provider.findModel("llama3:8b").isPresent();
    int contextLength = provider.contextLength("llama3:8b");

    // Assert
    assertThat(found).isTrue();
    assertThat(contextLength).isEqualTo(8192);
    assertThat(provider.provider()).isEqualTo(GPU_BOX);
    assertThat(provider.displayName()).isEqualTo("GPU box");
    assertThat(provider.defaultModel()).isEqualTo("llama3:8b");
    ollama.verify(postRequestedFor(urlEqualTo("/api/show"))
        .withHeader("Authorization", equalTo("Bearer " + PROXY_KEY))
        .withHeader("X-Team", equalTo("research")));
    ollama.verify(getRequestedFor(urlEqualTo("/api/ps"))
        .withHeader("Authorization", equalTo("Bearer " + PROXY_KEY))
        .withHeader("X-Team", equalTo("research")));
  }

  @Test
  void create_UnreachableServer_NamesTheProviderAndItsAddress() {
    // Arrange
    LlmProviderAdapters provider = create("http://localhost:1", Optional.empty());

    // Act & Assert
    assertThatThrownBy(provider::listModels)
        .isInstanceOfSatisfying(LlmUnavailableException.class, error -> {
          assertThat(error.getProvider()).isEqualTo(GPU_BOX);
          assertThat(error.getBaseUrl()).isEqualTo("http://localhost:1");
        });
  }

  @Test
  void create_ProviderOfAnotherKind_IsRefused() {
    // Arrange
    OllamaProviderFactory factory = OllamaTestSupport.factory(ollama.baseUrl());
    ProviderDefinition claude = new ProviderDefinition(ProviderId.ANTHROPIC, "Claude API",
        ProviderKind.ANTHROPIC, null, URI.create("https://api.anthropic.com"), "claude-opus-5-5",
        List.of(), Map.of(), null, Map.of(), ProviderSource.ENVIRONMENT, null);

    // Act & Assert
    assertThatThrownBy(() -> factory.create(claude, Optional.empty()))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("anthropic");
  }

  private static LlmProviderAdapters create(String baseUrl, Optional<Secret> key) {
    return OllamaTestSupport.factory("http://localhost:11434").create(new ProviderDefinition(
        GPU_BOX, "GPU box", ProviderKind.OLLAMA, OllamaProviderFactory.PRESET,
        URI.create(baseUrl), "llama3:8b", List.of(new ProviderModel("llama3:8b", 8192, false)),
        Map.of("X-Team", "research"), null, Map.of(), ProviderSource.STORED, null), key);
  }
}
