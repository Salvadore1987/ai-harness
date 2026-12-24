package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.CancelTurnCommand;
import dev.localllm.harness.application.dto.command.RunAgentTurnCommand;
import dev.localllm.harness.application.dto.command.SendMessageCommand;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.exception.AgentEngineUnavailableException;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.fixture.FakeChatModelPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.FakeSubAgents;
import dev.localllm.harness.application.fixture.FakeToolCallInspectorPort;
import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderCapabilities;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderState;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.port.in.SaveModelMemoryUseCase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class AgentEngineTurnTest {

  private static final ProviderId CLAUDE_CODE = new ProviderId("claude-code");
  private static final ProviderInfo ENGINE_PROVIDER = new ProviderInfo(CLAUDE_CODE,
      ProviderKind.CLAUDE_CODE, "Claude Code", true, "sonnet",
      ProviderCapabilities.AGENT_ENGINE);
  private static final String MODEL = "sonnet";
  private static final Path CWD = Path.of("/work/project");
  private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

  private final TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
  private final SessionId sessionId = SessionId.newId();
  private final InMemoryConversationPort conversation = new InMemoryConversationPort();
  private final FakeChatModelPort chatModel = new FakeChatModelPort();
  private final FakeAgentEnginePort engine = new FakeAgentEnginePort();
  private final FakeToolExecutorPort tools =
      new FakeToolExecutorPort("read_file", "run_shell", SaveModelMemoryUseCase.TOOL_NAME);
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final FakeSessionCatalogPort catalog = new FakeSessionCatalogPort();
  private final InMemorySessionSettingsPort settings = new InMemorySessionSettingsPort();
  private final FakeInstructionsPort instructions = new FakeInstructionsPort();
  private final InMemorySkillCatalogPort skills = new InMemorySkillCatalogPort();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final FakeApprovalPort user = new FakeApprovalPort();
  private final FakeSubAgents subAgents = new FakeSubAgents();
  private TurnCancellation cancellation = new TurnCancellation();
  private AgentLoopService agent;
  private SendMessageService chat;

  @BeforeEach
  void setUp() {
    SessionRegistrar registrar =
        new SessionRegistrar(catalog, settings, settings,
            Clock.fixed(NOW, ZoneOffset.UTC));
    SystemPromptBuilder prompt = new SystemPromptBuilder(instructions,
        new InMemoryMemoryPort().catalog(),
        skills.catalog(), new InMemoryKnowledgeCatalogPort().catalog(),
        criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000));
    ConversationCompactor compactor = new ConversationCompactor(conversation, chatModel,
        new ContextMeter(new FixedContextBudgetPort(65536), new ContextPolicy(0.8, 0.25, 4.0)));
    ToolLoop loop = new ToolLoop(conversation, registrar, chatModel,
        FakeApprovalPort.consentingGuard(tools, cancellation),
        output, compactor,
        prompt, cancellation, new AgentPolicy(4, 2), mapper);
    AgentEngineTurn engineTurn = new AgentEngineTurn(
        new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA, ENGINE_PROVIDER), engine,
        conversation, registrar,
        new ToolCallGuard(tools, new FakeToolCallInspectorPort(),
            new InMemoryPermissionSettingsPort(), user, cancellation, subAgents,
            new InMemoryAgentCatalogPort().creator(),
            new AgentParallelLimit(4)),
        output, prompt, cancellation, mapper);
    TurnTools turnTools = new TurnTools(tools, skills.catalog(),
            new InMemoryKnowledgeCatalogPort().catalog(), output,
            agents.tool());
    agent = new AgentLoopService(loop, engineTurn, turnTools, mapper);
    chat = new SendMessageService(conversation, registrar, chatModel, output, compactor, prompt,
        loop, engineTurn, turnTools, mapper);
  }

  @Test
  void agentTurn_EngineProvider_HandsTheWholeTurnToTheEngine() {
    // Arrange
    instructions.withGlobal("Пиши тесты по AAA.");
    engine.answer("Готово", state("cc-session-1"));

    // Act
    TurnResult result = agent.execute(agentCommand("Прочитай README"));

    // Assert
    assertThat(chatModel.requests()).isEmpty();
    AgentEngineRequest request = engine.requests().getFirst();
    assertThat(request.sessionId()).isEqualTo(sessionId);
    assertThat(request.workingDirectory()).isEqualTo(CWD);
    assertThat(request.model()).isEqualTo(MODEL);
    assertThat(request.mode()).isEqualTo(PromptMode.AGENT);
    assertThat(request.text()).isEqualTo("Прочитай README");
    assertThat(request.systemPrompt()).contains("Пиши тесты по AAA.", "# Memory");
    assertThat(request.engineState()).isNull();
    assertThat(engine.offeredTools().getFirst()).extracting(ToolSpec::name)
        .containsExactly("read_file", "run_shell", "memory_save");
    assertThat(result.content()).isEqualTo("Готово");
    assertThat(result.status()).isEqualTo(TurnStatus.COMPLETED);
    assertThat(output.results()).containsExactly(result);
    assertThat(output.content()).containsExactly("Готово");
  }

  @Test
  void agentTurn_ToolCalls_ExecutesShowsAndStoresThemInOrder() {
    // Arrange
    ToolCall read = new ToolCall("c1", "read_file", "{\"path\":\"README.md\"}");
    engine.thenCall(read).answer("Прочитал", state("cc-1"));

    // Act
    agent.execute(agentCommand("Прочитай README"));

    // Assert
    assertThat(tools.executed()).containsExactly(read);
    assertThat(tools.workingDirectories()).containsExactly(CWD);
    assertThat(output.toolCalls()).containsExactly(read);
    assertThat(output.toolResults()).extracting(ToolResult::output)
        .containsExactly("read_file {\"path\":\"README.md\"}");
    assertThat(conversation.history(sessionId))
        .extracting(ChatMessage::role, ChatMessage::content)
        .containsExactly(
            tuple(Role.USER, "Прочитай README"),
            tuple(Role.ASSISTANT, ""),
            tuple(Role.TOOL_RESULT, "read_file {\"path\":\"README.md\"}"),
            tuple(Role.ASSISTANT, "Прочитал"));
    assertThat(conversation.history(sessionId).get(1).toolCalls()).containsExactly(read);
    assertThat(catalog.find(sessionId)).isPresent();
  }

  @Test
  void agentTurn_UnknownTool_IsRejectedWithoutExecution() {
    // Arrange
    ToolCall unknown = new ToolCall("c1", "web_search", "{}");
    engine.thenCall(unknown).answer("ok", null);

    // Act
    agent.execute(agentCommand("Hi"));

    // Assert
    assertThat(tools.executed()).isEmpty();
    assertThat(engine.results()).singleElement()
        .satisfies(result -> assertThat(result.error()).isTrue())
        .satisfies(result -> assertThat(result.output()).startsWith("Unknown tool web_search"));
  }

  @Test
  void agentTurn_PlanMode_RefusesTheCommandOfTheEngine() {
    // Arrange
    engine.thenCall(new ToolCall("c1", "run_shell", "{}")).answer("ok", null);

    // Act
    agent.execute(new RunAgentTurnCommand(sessionId, CWD, CLAUDE_CODE, MODEL, "Hi",
        true, true, true, PermissionMode.PLAN, "", false));

    // Assert
    assertThat(tools.executed()).isEmpty();
    assertThat(engine.results()).singleElement()
        .satisfies(result -> assertThat(result.output()).contains("plan mode"));
  }

  @Test
  void agentTurn_NextTurn_GetsTheEngineStateOfTheLastAnswerBack() {
    // Arrange
    engine.answer("Первый", state("cc-session-1"));
    agent.execute(agentCommand("Первый"));
    engine.answer("Второй", state("cc-session-1"));

    // Act
    agent.execute(agentCommand("Второй"));

    // Assert
    assertThat(engine.requests()).extracting(AgentEngineRequest::engineState)
        .containsExactly(null, state("cc-session-1"));
  }

  @Test
  void agentTurn_StateOfAnotherProvider_IsNotHandedToTheEngine() {
    // Arrange
    conversation.append(sessionId, new ChatMessage(Role.USER, "Hi"));
    conversation.append(sessionId, ChatMessage.assistant("Hello", List.of(),
        new ProviderState(ProviderId.ANTHROPIC, "signed-thinking")));
    engine.answer("ok", state("cc-1"));

    // Act
    agent.execute(agentCommand("Again"));

    // Assert
    assertThat(engine.requests().getFirst().engineState()).isNull();
  }

  @Test
  void agentTurn_Thinking_IsShownAndRecorded() {
    // Arrange
    engine.thinking("Думаю").answer("ok", null);

    // Act
    agent.execute(agentCommand("Hi"));

    // Assert
    assertThat(output.thinking()).containsExactly("Думаю");
    assertThat(conversation.thinking(sessionId)).containsExactly("Думаю");
  }

  @Test
  void agentTurn_EngineUnavailable_LeavesHistoryUnchanged() {
    // Arrange
    engine.failWith(new AgentEngineUnavailableException(
        CLAUDE_CODE, ProviderKind.CLAUDE_CODE, "HTTP 401", null));

    // Act / Assert
    assertThatThrownBy(() -> agent.execute(agentCommand("Hi")))
        .isInstanceOf(AgentEngineUnavailableException.class)
        .hasMessageContaining("HTTP 401");
    assertThat(conversation.history(sessionId)).isEmpty();
    assertThat(catalog.find(sessionId)).isEmpty();
  }

  @Test
  void agentTurn_SingleTurnCancelledBeforeItsStart_DoesNotAskTheEngine() {
    // Arrange
    cancellation = new TurnCancellation().forSingleTurn();
    setUp();
    cancellation.request();

    // Act
    TurnResult result = agent.execute(agentCommand("Hi"));

    // Assert
    assertThat(result.status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(engine.requests()).isEmpty();
    assertThat(conversation.history(sessionId).getLast().content()).isEqualTo("\n[cancelled]");
  }

  @Test
  void agentTurn_CancelledBeforeACall_RejectsTheCallAndMarksTheAnswer() {
    // Arrange
    CancelTurnService cancel = new CancelTurnService(chatModel, cancellation, engine);
    ToolCall shell = new ToolCall("c1", "run_shell", "{\"command\":\"ls\"}");
    engine.cancelBeforeCalls(() -> cancel.execute(new CancelTurnCommand(sessionId)))
        .thenCall(shell).status(TurnStatus.CANCELLED).answer("Частично", state("cc-1"));

    // Act
    TurnResult result = agent.execute(agentCommand("Hi"));

    // Assert
    assertThat(tools.executed()).isEmpty();
    assertThat(engine.cancelled()).containsExactly(sessionId);
    assertThat(engine.results()).singleElement()
        .satisfies(rejected -> assertThat(rejected.error()).isTrue());
    assertThat(result.status()).isEqualTo(TurnStatus.CANCELLED);
    assertThat(conversation.history(sessionId).getLast().content())
        .isEqualTo("Частично\n[cancelled]");
  }

  @Test
  void chatTurn_EngineProvider_RunsInTheEngineWithoutTools() {
    // Arrange
    engine.answer("Привет", state("cc-1"));

    // Act
    TurnResult result = chat.execute(new SendMessageCommand(
        sessionId, CWD, CLAUDE_CODE, MODEL, "Привет", false, true, true, true, "", false));

    // Assert
    assertThat(chatModel.requests()).isEmpty();
    assertThat(engine.requests().getFirst().mode()).isEqualTo(PromptMode.CHAT);
    assertThat(engine.offeredTools().getFirst()).isEmpty();
    assertThat(result.content()).isEqualTo("Привет");
    assertThat(conversation.history(sessionId)).extracting(ChatMessage::role)
        .containsExactly(Role.USER, Role.ASSISTANT);
  }

  @Test
  void chatTurn_EngineProviderWithAnAgent_GetsOnlyAgentRunAndAsksForConsent() {
    // Arrange
    agents.save(new AgentDefinition("reviewer", "Reviews code", "ollama", "qwen3.5:27b", false,
        List.of(), "You are a reviewer.", null, null, Map.of()), null, null);
    user.answer(ApprovalDecision.allow()).answer(ApprovalDecision.reject(""));
    engine.thenCall(new ToolCall("c1", "agent_run", "reviewer: first"),
        new ToolCall("c2", "agent_run", "reviewer: second")).answer("ok", state("cc-1"));

    // Act
    chat.execute(new SendMessageCommand(sessionId, CWD, CLAUDE_CODE, MODEL, "Check the code",
        false, true, true, true, "Check the code", false));

    // Assert
    assertThat(engine.offeredTools().getFirst()).extracting(ToolSpec::name)
        .containsExactly("agent_run");
    assertThat(user.requests()).extracting(ApprovalRequest::reason)
        .containsExactly(ApprovalReason.AGENT_RUN, ApprovalReason.AGENT_RUN);
    assertThat(subAgents.started()).singleElement().satisfies(command ->
        assertThat(command.call().id()).isEqualTo("c1"));
    assertThat(engine.results()).extracting(ToolResult::error).containsExactly(false, true);
  }

  @Test
  void agentTurn_StandardProvider_RunsInTheToolLoop() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("ok"));

    // Act
    agent.execute(new RunAgentTurnCommand(
        sessionId, CWD, ProviderId.OLLAMA, "qwen3.5:27b", "Hi", false, false, true,
        PermissionMode.AUTO, "", false));

    // Assert
    assertThat(chatModel.requests()).hasSize(1);
    assertThat(engine.requests()).isEmpty();
  }

  private RunAgentTurnCommand agentCommand(String text) {
    return new RunAgentTurnCommand(sessionId, CWD, CLAUDE_CODE, MODEL, text,
        true, true, true, PermissionMode.AUTO, "", false);
  }

  private static ProviderState state(String sessionData) {
    return new ProviderState(CLAUDE_CODE, sessionData);
  }
}
