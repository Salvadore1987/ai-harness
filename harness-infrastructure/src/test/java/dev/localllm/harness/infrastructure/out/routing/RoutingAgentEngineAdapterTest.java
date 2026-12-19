package dev.localllm.harness.infrastructure.out.routing;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeLlmProviderAdapters;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ProviderCapabilities;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.infrastructure.out.routing.mapper.ProviderInfoMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class RoutingAgentEngineAdapterTest {

  private static final ProviderId CLAUDE_CODE = new ProviderId("claude-code");
  private static final ToolGateway NO_TOOLS = new ToolGateway() {
    @Override
    public List<ToolSpec> tools() {
      return List.of();
    }

    @Override
    public ToolResult call(ToolCall call) {
      return ToolResult.rejected(call, "no tools");
    }
  };

  private final SessionId sessionId = SessionId.newId();
  private final FakeAgentEnginePort engine = new FakeAgentEnginePort();
  private final FakeLlmProviderAdapters claudeCode =
      new FakeLlmProviderAdapters(CLAUDE_CODE, true, "sonnet", 200_000)
          .ofKind(ProviderKind.CLAUDE_CODE).withAgentEngine(engine);
  private final FakeLlmProviderAdapters ollama =
      new FakeLlmProviderAdapters(ProviderId.OLLAMA, true, "qwen3.5:27b", 65536);

  @Test
  void runTurn_ForEngineProvider_GoesToItsEngine() {
    // Arrange
    engine.answer("from claude code", null);
    RoutingAgentEngineAdapter router = new RoutingAgentEngineAdapter(registry());

    // Act
    ChatCompletion completion =
        router.runTurn(request(CLAUDE_CODE), NO_TOOLS, new RecordingTurnOutputPort());

    // Assert
    assertThat(completion.content()).isEqualTo("from claude code");
    assertThat(engine.requests()).hasSize(1);
  }

  @Test
  void runTurn_ForProviderWithoutEngine_ThrowsProviderUnavailable() {
    // Arrange
    RoutingAgentEngineAdapter router = new RoutingAgentEngineAdapter(registry());
    AgentEngineRequest request = request(ProviderId.OLLAMA);
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();

    // Act & Assert
    assertThatThrownBy(() -> router.runTurn(request, NO_TOOLS, output))
        .isInstanceOf(ProviderUnavailableException.class);
  }

  @Test
  void compact_ForEngineProvider_GoesToItsEngine() {
    // Arrange
    engine.compactWith(new CompactionOutcome(true, true, 900, 100));
    RoutingAgentEngineAdapter router = new RoutingAgentEngineAdapter(registry());

    // Act
    CompactionOutcome outcome = router.compact(request(CLAUDE_CODE));

    // Assert
    assertThat(outcome).isEqualTo(new CompactionOutcome(true, true, 900, 100));
    assertThat(engine.compactions()).hasSize(1);
  }

  @Test
  void usage_SessionOfAnEngine_ReturnsWhatItReported() {
    // Arrange
    EngineUsage reported =
        new EngineUsage(CLAUDE_CODE, "claude-sonnet-5-5", 1200, 200_000, 64_000, 0.01);
    engine.reportUsage(sessionId, reported);
    RoutingAgentEngineAdapter router = new RoutingAgentEngineAdapter(registry());

    // Act & Assert
    assertThat(router.usage(sessionId)).hasValue(reported);
    assertThat(router.usage(SessionId.newId())).isEmpty();
  }

  @Test
  void cancel_DuringTurn_GoesToTheEngineOfTheSession() {
    // Arrange
    RoutingAgentEngineAdapter router = new RoutingAgentEngineAdapter(registry());
    engine.cancelBeforeCalls(() -> router.cancel(sessionId));

    // Act
    router.runTurn(request(CLAUDE_CODE), NO_TOOLS, new RecordingTurnOutputPort());
    router.cancel(sessionId);

    // Assert
    assertThat(engine.cancelled()).containsExactly(sessionId);
  }

  @Test
  void close_Always_ReachesEveryEngine() {
    // Arrange
    RoutingAgentEngineAdapter router = new RoutingAgentEngineAdapter(registry());

    // Act
    router.close(sessionId);

    // Assert
    assertThat(engine.closed()).containsExactly(sessionId);
  }

  @Test
  void listProviders_EngineProvider_DeclaresThatItDrivesTheAgentLoop() {
    // Arrange
    ProviderCatalogAdapter providers =
        new ProviderCatalogAdapter(registry(), Mappers.getMapper(ProviderInfoMapper.class));

    // Act
    List<ProviderInfo> result = providers.listProviders();

    // Assert
    assertThat(result).extracting(ProviderInfo::provider, ProviderInfo::capabilities)
        .containsExactly(
            tuple(ProviderId.OLLAMA, ProviderCapabilities.STANDARD),
            tuple(CLAUDE_CODE, ProviderCapabilities.AGENT_ENGINE));
  }

  private LlmProviderRegistry registry() {
    return LlmProviderRegistry.of(List.of(claudeCode, ollama));
  }

  private AgentEngineRequest request(ProviderId provider) {
    return new AgentEngineRequest(sessionId, Path.of("/work"), provider, "sonnet",
        PromptMode.AGENT, false, "", "hi", null);
  }
}
