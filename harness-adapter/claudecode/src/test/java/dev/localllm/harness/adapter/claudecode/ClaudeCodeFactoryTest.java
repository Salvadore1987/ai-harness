package dev.localllm.harness.adapter.claudecode;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeAuth;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeOptions;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeProperties;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeSettings;
import dev.localllm.harness.adapter.claudecode.fixture.FakeToolServerPort;
import dev.localllm.harness.adapter.claudecode.mapper.ClaudeCodeMapper;
import dev.localllm.harness.adapter.claudecode.process.ClaudeInstallation;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonReader;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonWriter;
import dev.localllm.harness.application.model.ProviderCapabilities;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderOption;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaudeCodeFactoryTest {

  private static final ProviderId PROVIDER = new ProviderId("claude-code");
  private static final URI API_URL = URI.create("https://api.anthropic.com");
  private static final Path CLAUDE = Path.of("/usr/local/bin/claude");

  private static final ClaudeCodeProperties PROPERTIES = new ClaudeCodeProperties(
      Duration.ofSeconds(7), Duration.ofSeconds(1), Duration.ofSeconds(30), 150_000);

  private final ClaudeCodeFactory factory = new ClaudeCodeFactory(PROPERTIES,
      new FakeToolServerPort(),
      new StreamJsonReader(), new StreamJsonWriter(), Mappers.getMapper(ClaudeCodeMapper.class),
      new ClaudeInstallation(Map.of(), Duration.ofSeconds(1)), Path.of("/tmp"));

  @Test
  void presets_Always_OffersClaudeCodeWithAliasesAndOptions() {
    // Act
    List<ProviderPreset> presets = factory.presets();

    // Assert
    assertThat(presets).singleElement().satisfies(preset -> {
      assertThat(preset.id()).isEqualTo(ClaudeCodeFactory.PRESET);
      assertThat(preset.kind()).isEqualTo(ProviderKind.CLAUDE_CODE);
      assertThat(preset.defaultModel()).isEqualTo("fable");
      assertThat(preset.keyRequired()).isFalse();
      assertThat(preset.models()).extracting(ProviderModel::name)
          .containsExactly("fable", "opus", "sonnet", "haiku", "opus[1m]", "sonnet[1m]");
      assertThat(preset.options()).extracting(ProviderOption::name)
          .containsExactly("executable", "auth", "effort", "maxTurns");
      assertThat(preset.keyRequired(Map.of("auth", "api-key"))).isTrue();
      assertThat(preset.keyRequired(Map.of("auth", "subscription"))).isFalse();
    });
  }

  @Test
  void environmentProvider_Always_IsEmpty() {
    // Act & Assert
    assertThat(factory.environmentProvider()).isEmpty();
    assertThat(factory.environmentSecret()).isEmpty();
  }

  @Test
  void create_ClaudeCodeDefinition_DrivesTheAgentLoopWithAnEngine() {
    // Arrange
    ProviderDefinition definition = definition(Map.of(), API_URL, Map.of());

    // Act
    try (LlmProviderAdapters provider = factory.create(definition, Optional.empty())) {
      // Assert
      assertThat(provider.provider()).isEqualTo(PROVIDER);
      assertThat(provider.kind()).isEqualTo(ProviderKind.CLAUDE_CODE);
      assertThat(provider.capabilities()).isEqualTo(ProviderCapabilities.AGENT_ENGINE);
      assertThat(provider.agentEngine()).isPresent();
    }
  }

  @Test
  void create_DefinitionOfAnotherKind_Throws() {
    // Arrange
    ProviderDefinition ollama = new ProviderDefinition(ProviderId.OLLAMA, "Ollama",
        ProviderKind.OLLAMA, null, URI.create("http://localhost:11434"), "qwen", List.of(),
        Map.of(), null, Map.of(), ProviderSource.ENVIRONMENT, null);

    // Act & Assert
    assertThatThrownBy(() -> factory.create(ollama, Optional.empty()))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void settings_ApiKeyModeWithOptions_TakesKeyEffortAndTurnLimit() {
    // Arrange
    ProviderDefinition definition = definition(Map.of(ClaudeCodeOptions.AUTH, "api-key",
        ClaudeCodeOptions.EFFORT, "high", ClaudeCodeOptions.MAX_TURNS, "40"), API_URL, Map.of());

    // Act
    ClaudeCodeSettings settings = ClaudeCodeFactory.settings(definition,
        Optional.of(Secret.of("sk-ant-test-1234")), CLAUDE, PROPERTIES.startupTimeout());

    // Assert
    assertThat(settings.executable()).isEqualTo(CLAUDE);
    assertThat(settings.startupTimeout()).isEqualTo(Duration.ofSeconds(7));
    assertThat(settings.auth()).isEqualTo(ClaudeCodeAuth.API_KEY);
    assertThat(settings.apiKey()).isEqualTo("sk-ant-test-1234");
    assertThat(settings.effort()).isEqualTo("high");
    assertThat(settings.maxTurns()).isEqualTo(40);
    assertThat(settings.environment()).isEmpty();
  }

  @Test
  void settings_SubscriptionWithAStoredKey_NeverPassesTheKey() {
    // Arrange
    ProviderDefinition definition = definition(Map.of(), API_URL, Map.of());

    // Act
    ClaudeCodeSettings settings = ClaudeCodeFactory.settings(definition,
        Optional.of(Secret.of("sk-ant-test-1234")), CLAUDE, PROPERTIES.startupTimeout());

    // Assert
    assertThat(settings.auth()).isEqualTo(ClaudeCodeAuth.SUBSCRIPTION);
    assertThat(settings.apiKey()).isNull();
    assertThat(settings.effort()).isNull();
    assertThat(settings.maxTurns()).isNull();
  }

  @Test
  void settings_OwnAddressAndHeaders_PassesThemInTheEnvironment() {
    // Arrange
    Map<String, String> headers = new LinkedHashMap<>();
    headers.put("X-Team", "ml");
    headers.put("X-Trace", "on");
    ProviderDefinition definition =
        definition(Map.of(), URI.create("https://gateway.example.com/claude"), headers);

    // Act
    ClaudeCodeSettings settings =
        ClaudeCodeFactory.settings(definition, Optional.empty(), CLAUDE,
            PROPERTIES.startupTimeout());

    // Assert
    assertThat(settings.environment()).containsOnly(
        Map.entry(ClaudeCodeFactory.BASE_URL_VARIABLE, "https://gateway.example.com/claude"),
        Map.entry(ClaudeCodeFactory.HEADERS_VARIABLE, "X-Team: ml\nX-Trace: on"));
  }

  private static ProviderDefinition definition(Map<String, String> options, URI baseUrl,
      Map<String, String> headers) {
    Map<String, String> values = new LinkedHashMap<>(Map.of(ClaudeCodeOptions.AUTH,
        ClaudeCodeAuth.SUBSCRIPTION.value()));
    values.putAll(options);
    return new ProviderDefinition(PROVIDER, "Claude Code", ProviderKind.CLAUDE_CODE,
        ClaudeCodeFactory.PRESET, baseUrl, "opus", List.of(), headers, null, values,
        ProviderSource.STORED, null);
  }
}
