package dev.localllm.harness.adapter.claudecode.engine;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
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

import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeAuth;
import dev.localllm.harness.adapter.claudecode.config.ClaudeCodeSettings;
import dev.localllm.harness.adapter.claudecode.fixture.ClaudeCodeFixtures;
import dev.localllm.harness.adapter.claudecode.fixture.FakeClaude;
import dev.localllm.harness.adapter.claudecode.fixture.FakeToolServerPort;
import dev.localllm.harness.adapter.claudecode.mapper.ClaudeCodeMapper;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonReader;
import dev.localllm.harness.adapter.claudecode.protocol.StreamJsonWriter;
import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.exception.AgentEngineFailedException;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.CompactionOutcome;
import dev.localllm.harness.application.model.EngineUsage;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.TurnOutputPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

@DisabledOnOs(OS.WINDOWS)
class ClaudeCodeEngineTest {

  private static final ProviderId PROVIDER = new ProviderId("claude-code");
  private static final String MULTI_TURN_SESSION = "c6e7bc40-1a0d-4fe6-a976-936005599f44";
  private static final List<ToolSpec> TOOLS = List.of(
      new ToolSpec("read_file", "Reads a file", "{\"type\":\"object\"}", ToolSource.BUILTIN, null));
  private static final ToolGateway GATEWAY = gateway(TOOLS);
  private static final ToolGateway NO_TOOLS = gateway(List.of());

  @TempDir
  private Path directory;

  private final SessionId sessionId = SessionId.newId();
  private final FakeToolServerPort servers = new FakeToolServerPort();
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private FakeClaude claude;
  private ClaudeCodeEngine engine;

  @BeforeEach
  void setUp() {
    claude = FakeClaude.in(directory);
    engine = engine(ClaudeCodeAuth.SUBSCRIPTION);
  }

  @AfterEach
  void tearDown() {
    engine.close();
  }

  @Test
  void runTurn_ThreeTurns_RunInOneProcessAfterTheToolsAreConnected() throws Exception {
    // Arrange
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("multi-turn-tools"));

    // Act
    ChatCompletion first = engine.runTurn(request("Echo alpha", null), GATEWAY, output);
    ChatCompletion second = engine.runTurn(request("Call fail", first.providerState()),
        GATEWAY, output);
    ChatCompletion third = engine.runTurn(request("Is 1009 prime?", second.providerState()),
        GATEWAY, output);

    // Assert
    assertThat(first.content()).isEqualTo("The echo tool returned: ECHO:alpha");
    assertThat(second.content()).contains("boom: disk is on fire");
    assertThat(third.content()).startsWith("Yes, 1009 is prime");
    assertThat(List.of(first, second, third)).allSatisfy(completion -> {
      assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
      assertThat(completion.providerState())
          .isEqualTo(new ProviderState(PROVIDER, MULTI_TURN_SESSION));
    });
    assertThat(first.usage().completionTokens()).isEqualTo(73);
    assertThat(claude.starts()).hasSize(1);
    assertThat(claude.stdin().getFirst()).contains("\"mcp_status\"");
    assertThat(claude.stdin().get(1)).contains("\"type\":\"user\"", "Echo alpha");
    assertThat(servers.servers()).singleElement().satisfies(server -> {
      assertThat(server.tools()).isEqualTo(TOOLS);
      assertThat(server.binds()).isEqualTo(3);
      assertThat(server.unbinds()).isEqualTo(3);
    });
    assertThat(String.join("", output.thinking())).startsWith("I'm checking whether 1009");
    assertThat(claude.workingDirectory()).isEqualTo(directory.toRealPath().toString());
  }

  @Test
  void runTurn_NewSession_StartsWithASessionIdAndTheMcpConfig() {
    // Arrange
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("multi-turn-tools").getFirst());

    // Act
    engine.runTurn(request("Echo alpha", null), GATEWAY, output);

    // Assert
    List<String> arguments = claude.starts().getFirst();
    assertThat(arguments).contains("--session-id", "--mcp-config", "--allowedTools")
        .doesNotContain("--resume", "--bare");
    assertThat(claude.environment()).noneMatch(line -> line.startsWith("ANTHROPIC_API_KEY="));
  }

  @Test
  void runTurn_StoredEngineState_ResumesTheSession() {
    // Arrange
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("multi-turn-tools").getFirst());
    ProviderState stored = new ProviderState(PROVIDER, "74ac1210-e76e-4692-8c6e-271f985eb72d");

    // Act
    engine.runTurn(request("Echo alpha", stored), GATEWAY, output);

    // Assert
    assertThat(claude.starts().getFirst())
        .containsSubsequence("--resume", "74ac1210-e76e-4692-8c6e-271f985eb72d");
  }

  @Test
  void runTurn_ApiKey_PassesTheKeyInTheEnvironmentOnly() {
    // Arrange
    engine = engine(ClaudeCodeAuth.API_KEY);
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("multi-turn-tools").getFirst());

    // Act
    engine.runTurn(request("Echo alpha", null), GATEWAY, output);

    // Assert
    assertThat(claude.environment()).contains("ANTHROPIC_API_KEY=sk-test");
    assertThat(claude.starts().getFirst()).contains("--bare").doesNotContain("sk-test");
  }

  @Test
  void runTurn_HarnessServerRejected_IsUnavailableAndClosesTheServer() {
    // Arrange
    claude.then(ClaudeCodeFixtures.segments("startup-failed").getFirst());

    // Act & Assert
    assertThatThrownBy(() -> engine.runTurn(request("Hi", null), GATEWAY, output))
        .isInstanceOf(AgentEngineUnavailableException.class)
        .hasMessageContaining("failed")
        .hasMessageContaining("HTTP 401");
    assertThat(servers.servers()).singleElement()
        .satisfies(server -> assertThat(server.closed()).isTrue());
  }

  @Test
  void runTurn_HarnessServerPending_AsksAgainUntilItIsConnected() {
    // Arrange
    String pending = startupOk().replace("\"status\":\"connected\"", "\"status\":\"pending\"");
    claude.then(pending).then(startupOk())
        .then(ClaudeCodeFixtures.segments("multi-turn-tools").getFirst());

    // Act
    ChatCompletion completion = engine.runTurn(request("Echo alpha", null), GATEWAY, output);

    // Assert
    assertThat(completion.content()).isEqualTo("The echo tool returned: ECHO:alpha");
    assertThat(claude.stdin()).hasSize(3);
    assertThat(claude.stdin().subList(0, 2))
        .allSatisfy(line -> assertThat(line).contains("\"mcp_status\""));
    assertThat(claude.starts()).hasSize(1);
  }

  @Test
  void runTurn_NoAnswerToMcpStatus_IsUnavailableAfterTheTimeout() {
    // Arrange
    claude.then("");

    // Act & Assert
    assertThatThrownBy(() -> engine.runTurn(request("Hi", null), GATEWAY, output))
        .isInstanceOf(AgentEngineUnavailableException.class)
        .hasMessageContaining("did not report");
  }

  @Test
  void runTurn_ExitsAtStart_IsUnavailableWithStderr() {
    // Arrange
    claude.thenExit("", "Not logged in · Please run /login", 1);

    // Act & Assert
    assertThatThrownBy(() -> engine.runTurn(request("Hi", null), GATEWAY, output))
        .isInstanceOf(AgentEngineUnavailableException.class)
        .hasMessageContaining("Not logged in");
  }

  @Test
  void runTurn_ApiError_FailsWithTheErrorAndKeepsTheProcess() {
    // Arrange
    List<String> chat = ClaudeCodeFixtures.segments("chat");
    claude.then(ClaudeCodeFixtures.segments("api-error-model")).then(chat);

    // Act & Assert
    assertThatThrownBy(() -> engine.runTurn(chatRequest("Hi"), NO_TOOLS, output))
        .isInstanceOf(AgentEngineFailedException.class)
        .hasMessageContaining("issue with the selected model")
        .hasMessageContaining("HTTP 404");
    ChatCompletion next = engine.runTurn(chatRequest("Hi again"), NO_TOOLS, output);
    assertThat(next.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(claude.starts()).hasSize(1);
  }

  @Test
  void runTurn_ExitsDuringTheTurn_FailsWithStderrAndStartsAnewNextTime() {
    // Arrange
    claude.then(startupOk()).thenExit("", "fatal: something broke", 3);

    // Act & Assert
    assertThatThrownBy(() -> engine.runTurn(request("Hi", null), GATEWAY, output))
        .isInstanceOf(AgentEngineFailedException.class)
        .hasMessageContaining("fatal: something broke");
    assertThat(servers.servers()).singleElement()
        .satisfies(server -> assertThat(server.closed()).isTrue());
  }

  @Test
  void chatTurn_NoTools_RunsOneModelTurnWithoutTheMcpServer() {
    // Arrange
    claude.then(ClaudeCodeFixtures.segments("chat"));

    // Act
    ChatCompletion completion = engine.runTurn(chatRequest("Hi"), NO_TOOLS, output);

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(servers.servers()).isEmpty();
    assertThat(claude.stdin()).singleElement().asString().contains("\"type\":\"user\"");
    assertThat(claude.starts().getFirst()).containsSubsequence("--max-turns", "1")
        .doesNotContain("--mcp-config");
  }

  @Test
  void chatTurn_WithATool_GetsTheMcpServerAndMayGoOnAfterACall() {
    // Arrange
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("chat"));

    // Act
    ChatCompletion completion =
        engine.runTurn(chatRequest("Hi"), gateway(agentRun("reviewer")), output);

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(servers.servers()).singleElement().satisfies(server ->
        assertThat(server.tools()).isEqualTo(agentRun("reviewer")));
    assertThat(claude.stdin().getFirst()).contains("\"mcp_status\"");
    assertThat(claude.starts().getFirst()).contains("--mcp-config", "--allowedTools")
        .doesNotContain("--max-turns");
  }

  @Test
  void chatTurn_AnotherAgentInTheDescription_RestartsAndResumesTheSession() {
    // Arrange
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("chat"));
    engine.runTurn(chatRequest("Hi"), gateway(agentRun("reviewer")), output);

    // Act
    engine.runTurn(chatRequest("Hi again"), gateway(agentRun("writer")), output);

    // Assert
    assertThat(claude.starts()).hasSize(2);
    assertThat(claude.starts().get(1)).contains("--resume");
    assertThat(servers.servers()).hasSize(2);
    assertThat(servers.servers().getFirst().closed()).isTrue();
  }

  @Test
  void cancel_DuringTheAnswer_InterruptsTheTurnAndKeepsTheProcess() {
    // Arrange
    List<String> interrupt = ClaudeCodeFixtures.segments("interrupt");
    claude.then(startupOk()).then(interrupt.get(0)).then(interrupt.get(1))
        .then(interrupt.get(4));
    TurnOutputPort cancelling = new CancellingOutput(output, () -> engine.cancel(sessionId));

    // Act
    ChatCompletion interrupted = engine.runTurn(request("Count", null), GATEWAY, cancelling);
    ChatCompletion next = engine.runTurn(request("Last number?", interrupted.providerState()),
        GATEWAY, output);

    // Assert
    assertThat(interrupted.status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(interrupted.content()).startsWith("1\n2\n3");
    assertThat(claude.stdin().get(2)).contains("\"control_request\"", "\"interrupt\"");
    assertThat(next.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(next.content()).startsWith("Last number written was 352");
    assertThat(claude.starts()).hasSize(1);
  }

  @Test
  void cancel_WhileTheProcessStarts_EndsTheTurnBeforeItsMessage() {
    // Arrange
    claude.then(startupOk());
    ToolGateway cancelling = new ToolGateway() {
      @Override
      public List<ToolSpec> tools() {
        engine.cancel(sessionId);
        return TOOLS;
      }

      @Override
      public ToolResult call(ToolCall call) {
        return GATEWAY.call(call);
      }
    };

    // Act
    ChatCompletion completion = engine.runTurn(request("Hi", null), cancelling, output);

    // Assert
    assertThat(completion.status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(claude.stdin()).singleElement().asString().contains("\"mcp_status\"");
    assertThat(servers.servers()).singleElement()
        .satisfies(server -> assertThat(server.closed()).isTrue());
  }

  @Test
  void runTurn_OtherModel_RestartsAndResumesTheSession() {
    // Arrange
    String turn = ClaudeCodeFixtures.segments("multi-turn-tools").getFirst();
    claude.then(startupOk()).then(turn);
    ChatCompletion first = engine.runTurn(request("Echo alpha", null), GATEWAY, output);

    // Act
    engine.runTurn(new AgentEngineRequest(sessionId, directory, PROVIDER, "opus",
        PromptMode.AGENT, false, "System prompt", "Again", first.providerState()),
        GATEWAY, output);

    // Assert
    assertThat(claude.starts()).hasSize(2);
    assertThat(claude.starts().get(1)).containsSubsequence("--model", "opus")
        .containsSubsequence("--resume", MULTI_TURN_SESSION);
    assertThat(servers.servers()).hasSize(2);
    assertThat(servers.servers().getFirst().closed()).isTrue();
  }

  @Test
  void close_Session_ClosesItsServer() {
    // Arrange
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("multi-turn-tools").getFirst());
    engine.runTurn(request("Echo alpha", null), GATEWAY, output);

    // Act
    engine.close(sessionId);

    // Assert
    assertThat(servers.servers().getFirst().closed()).isTrue();
  }

  private ClaudeCodeEngine engine(ClaudeCodeAuth auth) {
    ClaudeCodeSettings settings = new ClaudeCodeSettings(claude.executable(), auth,
        auth == ClaudeCodeAuth.API_KEY ? "sk-test" : null, null, null, Duration.ofSeconds(2),
        Map.of());
    return new ClaudeCodeEngine(PROVIDER, settings, servers, new StreamJsonReader(),
        new StreamJsonWriter(), Mappers.getMapper(ClaudeCodeMapper.class));
  }

  private AgentEngineRequest request(String text, @Nullable ProviderState state) {
    return new AgentEngineRequest(sessionId, directory, PROVIDER, "haiku", PromptMode.AGENT,
        true, "System prompt", text, state);
  }

  @Test
  void usage_AfterATurn_ReportsTheModelWindowAndCost() {
    // Arrange
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("multi-turn-tools"));
    ChatCompletion first = engine.runTurn(request("Echo alpha", null), GATEWAY, output);
    engine.runTurn(request("Call fail", first.providerState()), GATEWAY, output);

    // Act
    Optional<EngineUsage> usage = engine.usage(sessionId);

    // Assert
    assertThat(usage).hasValueSatisfying(reported -> {
      assertThat(reported.provider()).isEqualTo(PROVIDER);
      assertThat(reported.model()).isEqualTo("claude-haiku-5-5");
      assertThat(reported.contextWindow()).isEqualTo(1_000_000);
      assertThat(reported.maxOutputTokens()).isEqualTo(128_000);
      assertThat(reported.usedTokens()).isPositive();
      assertThat(reported.totalCostUsd()).isCloseTo(0.00020357 + 0.0002867, within(1e-9));
    });
    assertThat(engine.usage(SessionId.newId())).isEmpty();
  }

  @Test
  void compact_RunningSession_SendsCompactAndReportsTheTokens() {
    // Arrange
    claude.then(startupOk()).then(ClaudeCodeFixtures.segments("multi-turn-tools").getFirst())
        .then(ClaudeCodeFixtures.segments("resume-compact").get(1));
    ChatCompletion first = engine.runTurn(request("Echo alpha", null), GATEWAY, output);

    // Act
    CompactionOutcome outcome = engine.compact(compactRequest(first.providerState()));

    // Assert
    assertThat(outcome).isEqualTo(new CompactionOutcome(true, true, 2640, 1177));
    assertThat(claude.starts()).hasSize(1);
    assertThat(claude.stdin().getLast()).contains("\"content\":\"/compact\"");
    assertThat(engine.usage(sessionId)).hasValueSatisfying(
        usage -> assertThat(usage.usedTokens()).isEqualTo(1177));
  }

  @Test
  void compact_StoredSessionWithoutProcess_ResumesItWithoutTools() {
    // Arrange
    claude.then(ClaudeCodeFixtures.segments("resume-compact").get(1));
    ProviderState stored = new ProviderState(PROVIDER, "74ac1210-e76e-4692-8c6e-271f985eb72d");

    // Act
    CompactionOutcome outcome = engine.compact(compactRequest(stored));

    // Assert
    assertThat(outcome.compacted()).isTrue();
    assertThat(claude.starts().getFirst())
        .containsSubsequence("--resume", "74ac1210-e76e-4692-8c6e-271f985eb72d")
        .doesNotContain("--mcp-config");
    assertThat(servers.servers()).isEmpty();
  }

  @Test
  void compact_SessionClaudeCodeDoesNotKnow_CompactsNothingAndStartsNothing() {
    // Act
    CompactionOutcome outcome = engine.compact(compactRequest(null));

    // Assert
    assertThat(outcome.compacted()).isFalse();
    assertThat(claude.starts()).isEmpty();
  }

  private AgentEngineRequest compactRequest(@Nullable ProviderState state) {
    return new AgentEngineRequest(sessionId, directory, PROVIDER, "haiku", PromptMode.CHAT,
        false, "", "/compact", state);
  }

  private AgentEngineRequest chatRequest(String text) {
    return new AgentEngineRequest(sessionId, directory, PROVIDER, "haiku", PromptMode.CHAT,
        false, "System prompt", text, null);
  }

  private static List<ToolSpec> agentRun(String agent) {
    return List.of(new ToolSpec(
        "agent_run", "Agents: " + agent, "{\"type\":\"object\"}", ToolSource.BUILTIN, null));
  }

  private static ToolGateway gateway(List<ToolSpec> tools) {
    return new ToolGateway() {
      @Override
      public List<ToolSpec> tools() {
        return tools;
      }

      @Override
      public ToolResult call(ToolCall call) {
        return ToolResult.rejected(call, "not used");
      }
    };
  }

  private static String startupOk() {
    return ClaudeCodeFixtures.segments("startup-ok").getFirst();
  }

  /** Cancels the turn on the first fragment of the answer, as a user would. */
  private static final class CancellingOutput implements TurnOutputPort {

    private final TurnOutputPort delegate;
    private final Runnable cancel;
    private final List<String> content = new ArrayList<>();

    private CancellingOutput(TurnOutputPort delegate, Runnable cancel) {
      this.delegate = delegate;
      this.cancel = cancel;
    }

    @Override
    public void onThinking(String text) {
      delegate.onThinking(text);
    }

    @Override
    public void onContent(String text) {
      if (content.isEmpty()) {
        cancel.run();
      }
      content.add(text);
      delegate.onContent(text);
    }

    @Override
    public void onToolCall(ToolCall call) {
      delegate.onToolCall(call);
    }

    @Override
    public void onToolResult(ToolResult result) {
      delegate.onToolResult(result);
    }

    @Override
    public void onComplete(TurnResult result) {
      delegate.onComplete(result);
    }

    @Override
    public void onCompaction(CompactionResult result) {
      delegate.onCompaction(result);
    }

    @Override
    public void onMemoryChanged(MemoryChangeResult change) {
      delegate.onMemoryChanged(change);
    }
  }
}
