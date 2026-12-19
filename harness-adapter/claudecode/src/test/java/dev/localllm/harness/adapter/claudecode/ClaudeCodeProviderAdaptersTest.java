package dev.localllm.harness.adapter.claudecode;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeOptions;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeProperties;
import dev.localllm.harness.adapter.claudecode.fixture.ClaudeCodeFixtures;
import dev.localllm.harness.adapter.claudecode.fixture.FakeClaude;
import dev.localllm.harness.adapter.claudecode.fixture.FakeToolServerPort;
import dev.localllm.harness.adapter.claudecode.mapper.ClaudeCodeMapper;
import dev.localllm.harness.adapter.claudecode.process.ClaudeInstallation;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonReader;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonWriter;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.ToolGateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisabledOnOs(OS.WINDOWS)
class ClaudeCodeProviderAdaptersTest {

  private static final ProviderId PROVIDER = new ProviderId("claude-code");
  private static final int FALLBACK_CONTEXT = 150_000;
  private static final List<ProviderModel> MODELS = List.of(
      new ProviderModel("sonnet", 1_000_000, true),
      new ProviderModel("claude-sonnet-5-5", null, true));
  private static final ToolGateway NO_TOOLS = new ToolGateway() {
    @Override
    public List<ToolSpec> tools() {
      return List.of();
    }

    @Override
    public ToolResult call(ToolCall call) {
      return ToolResult.rejected(call, "not used");
    }
  };

  @TempDir
  private Path directory;

  private FakeClaude claude;
  private ClaudeCodeFactory factory;
  private final List<LlmProviderAdapters> created = new ArrayList<>();

  @BeforeEach
  void setUp() {
    claude = FakeClaude.in(directory);
    factory = factory(Duration.ofSeconds(30));
  }

  private ClaudeCodeFactory factory(Duration recheckAfter) {
    return new ClaudeCodeFactory(
        new ClaudeCodeProperties(Duration.ofSeconds(2), Duration.ofSeconds(5), recheckAfter,
            FALLBACK_CONTEXT),
        new FakeToolServerPort(), new StreamJsonReader(),
        new StreamJsonWriter(), Mappers.getMapper(ClaudeCodeMapper.class),
        new ClaudeInstallation(Map.of("PATH", "/nonexistent", "SHELL", "/usr/bin/false"),
            Duration.ofSeconds(5)), directory);
  }

  @AfterEach
  void tearDown() {
    created.forEach(LlmProviderAdapters::close);
  }

  @Test
  void isAvailable_ClaudeAnswersVersion_ReturnsTrue() {
    // Arrange
    LlmProviderAdapters provider = provider(Map.of(), null);

    // Act & Assert
    assertThat(provider.isAvailable()).isTrue();
    assertThat(claude.starts()).singleElement().isEqualTo(List.of("--version"));
  }

  @Test
  void isAvailable_FoundOnce_DoesNotRunClaudeAgain() {
    // Arrange
    LlmProviderAdapters provider = provider(Map.of(), null);
    provider.isAvailable();

    // Act
    boolean available = provider.isAvailable();

    // Assert
    assertThat(available).isTrue();
    assertThat(claude.starts()).hasSize(1);
  }

  @Test
  void isAvailable_NoClaude_ReturnsFalse() {
    // Arrange
    LlmProviderAdapters provider = provider(
        Map.of(ClaudeCodeOptions.EXECUTABLE, directory.resolve("missing").toString()), null);

    // Act & Assert
    assertThat(provider.isAvailable()).isFalse();
  }

  @Test
  void isAvailable_NotFoundBeforeTheRecheck_DoesNotLookAgain() throws IOException {
    // Arrange
    Path later = directory.resolve("later");
    LlmProviderAdapters provider = provider(
        Map.of(ClaudeCodeOptions.EXECUTABLE, later.toString()), null);
    provider.isAvailable();
    Files.copy(claude.executable(), later, StandardCopyOption.COPY_ATTRIBUTES);

    // Act & Assert
    assertThat(provider.isAvailable()).isFalse();
  }

  @Test
  void isAvailable_NotFoundAndRecheckDue_FindsClaudeInstalledMeanwhile() throws IOException {
    // Arrange
    factory = factory(Duration.ZERO);
    Path later = directory.resolve("later");
    LlmProviderAdapters provider = provider(
        Map.of(ClaudeCodeOptions.EXECUTABLE, later.toString()), null);
    provider.isAvailable();
    Files.copy(claude.executable(), later, StandardCopyOption.COPY_ATTRIBUTES);

    // Act & Assert
    assertThat(provider.isAvailable()).isTrue();
  }

  @Test
  void isAvailable_ApiKeyModeWithoutKey_ReturnsFalseWithoutRunningClaude() {
    // Arrange
    LlmProviderAdapters provider = provider(Map.of(ClaudeCodeOptions.AUTH, "api-key"), null);

    // Act & Assert
    assertThat(provider.isAvailable()).isFalse();
    assertThat(claude.starts()).isEmpty();
  }

  @Test
  void isAvailable_ApiKeyModeWithKey_ReturnsTrue() {
    // Arrange
    LlmProviderAdapters provider =
        provider(Map.of(ClaudeCodeOptions.AUTH, "api-key"), Secret.of("sk-ant-test-1234"));

    // Act & Assert
    assertThat(provider.isAvailable()).isTrue();
  }

  @Test
  void listModels_DefaultModelNotAmongTheModels_ListsItFirst() {
    // Arrange
    LlmProviderAdapters provider = provider(Map.of(), null);

    // Act
    List<ModelInfo> models = provider.listModels();

    // Assert
    assertThat(models).extracting(ModelInfo::name)
        .containsExactly("opus", "sonnet", "claude-sonnet-5-5");
    assertThat(models.getFirst().capabilities())
        .containsExactlyInAnyOrder(ModelCapability.THINKING, ModelCapability.TOOLS);
    assertThat(provider.findModel("claude-sonnet-5-5")).isPresent();
    assertThat(provider.findModel("gpt-5")).isEmpty();
  }

  @Test
  void contextLength_KnownAndUnknownWindow_TakesTheModelElseTheFallback() {
    // Arrange
    LlmProviderAdapters provider = provider(Map.of(), null);

    // Act & Assert
    assertThat(provider.contextLength("sonnet")).isEqualTo(1_000_000);
    assertThat(provider.contextLength("claude-sonnet-5-5"))
        .isEqualTo(FALLBACK_CONTEXT);
  }

  @Test
  void stream_SingleMessage_AnswersWithAChatTurnOfItsOwn() {
    // Arrange
    claude.then(ClaudeCodeFixtures.segments("chat"));
    LlmProviderAdapters provider = provider(Map.of(), null);
    List<ChatChunk> chunks = new ArrayList<>();
    ChatRequest request = new ChatRequest(PROVIDER, "haiku", List.of(
        new ChatMessage(Role.SYSTEM, "Be brief."), new ChatMessage(Role.USER, "Reply with OK")),
        false);

    // Act
    ChatCompletion completion = provider.stream(request, chunks::add);

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(completion.content()).startsWith("I can't call an echo tool here.");
    assertThat(chunks).isNotEmpty().allMatch(ChatChunk.Content.class::isInstance);
    assertThat(claude.starts().getFirst()).containsSubsequence("--model", "haiku")
        .containsSubsequence("--max-turns", "1");
    assertThat(claude.stdin()).singleElement().asString().contains("Reply with OK")
        .doesNotContain("User:");
  }

  @Test
  void stream_History_SendsItAsOneTranscript() {
    // Arrange
    claude.then(ClaudeCodeFixtures.segments("chat"));
    LlmProviderAdapters provider = provider(Map.of(), null);
    ChatRequest request = new ChatRequest(PROVIDER, "haiku", List.of(
        new ChatMessage(Role.USER, "Hi"), new ChatMessage(Role.ASSISTANT, "Hello"),
        new ChatMessage(Role.USER, "Summarize")), false);

    // Act
    provider.stream(request, chunk -> { });

    // Assert
    assertThat(claude.stdin()).singleElement().asString()
        .contains("User:\\nHi", "Assistant:\\nHello", "User:\\nSummarize");
  }

  @Test
  void runTurn_NoClaude_ThrowsUnavailableWithoutStartingAProcess() {
    // Arrange
    LlmProviderAdapters provider = provider(
        Map.of(ClaudeCodeOptions.EXECUTABLE, directory.resolve("missing").toString()), null);
    AgentEngineRequest request = new AgentEngineRequest(SessionId.newId(), directory, PROVIDER,
        "opus", PromptMode.AGENT, false, "", "Hi", null);

    // Act & Assert
    assertThatThrownBy(() -> provider.agentEngine().orElseThrow()
        .runTurn(request, NO_TOOLS, new RecordingTurnOutputPort()))
        .isInstanceOf(AgentEngineUnavailableException.class)
        .hasMessageContaining("not executable");
    assertThat(claude.starts()).isEmpty();
  }

  @Test
  void runTurn_ApiKeyModeWithoutKey_ThrowsUnavailable() {
    // Arrange
    LlmProviderAdapters provider = provider(Map.of(ClaudeCodeOptions.AUTH, "api-key"), null);
    AgentEngineRequest request = new AgentEngineRequest(SessionId.newId(), directory, PROVIDER,
        "opus", PromptMode.CHAT, false, "", "Hi", null);

    // Act & Assert
    assertThatThrownBy(() -> provider.agentEngine().orElseThrow()
        .runTurn(request, NO_TOOLS, new RecordingTurnOutputPort()))
        .isInstanceOf(AgentEngineUnavailableException.class)
        .hasMessageContaining("API key");
  }

  private LlmProviderAdapters provider(Map<String, String> options, @Nullable Secret key) {
    Map<String, String> values = new LinkedHashMap<>();
    values.put(ClaudeCodeOptions.EXECUTABLE, claude.executable().toString());
    values.put(ClaudeCodeOptions.AUTH, "subscription");
    values.putAll(options);
    ProviderDefinition definition = new ProviderDefinition(PROVIDER, "Claude Code",
        ProviderKind.CLAUDE_CODE, ClaudeCodeFactory.PRESET,
        URI.create("https://api.anthropic.com"), "opus", MODELS, Map.of(), null, values,
        ProviderSource.STORED, null);
    LlmProviderAdapters provider = factory.create(definition, Optional.ofNullable(key));
    created.add(provider);
    return provider;
  }
}
