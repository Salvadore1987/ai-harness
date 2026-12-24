package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.CancelTurnCommand;
import dev.localllm.harness.application.dto.command.RunSubAgentCommand;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.fixture.FakeChatModelPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeModelCatalogPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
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
import dev.localllm.harness.application.fixture.InMemorySubAgentRecordPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.AgentSeat;
import dev.localllm.harness.application.model.AgentTree;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.model.TranscriptEntry;
import dev.localllm.harness.application.model.TurnStatus;

import static org.assertj.core.api.Assertions.assertThat;

class RunSubAgentServiceTest {

  private static final Path CWD = Path.of("/work/project");
  private static final String MODEL = FakeModelCatalogPort.QWEN.name();
  private static final String CLAUDE = FakeModelCatalogPort.CLAUDE.name();
  private static final ProviderId ENGINE =
      FakeProviderCatalogPort.CLAUDE_CODE.provider();

  private final SessionId sessionId = SessionId.newId();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final FakeChatModelPort chatModel = new FakeChatModelPort();
  private final FakeAgentEnginePort engine = new FakeAgentEnginePort();
  private final FakeToolExecutorPort tools =
      new FakeToolExecutorPort("read_file", "write_file", "run_command", "save_answer",
          "memory_save", "memory_forget");
  private final FakeToolCallInspectorPort inspector = new FakeToolCallInspectorPort();
  private final InMemoryPermissionSettingsPort settings = new InMemoryPermissionSettingsPort();
  private final FakeApprovalPort user = new FakeApprovalPort();
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final TurnCancellation cancellation = new TurnCancellation();
  private final InMemorySubAgentRecordPort records = new InMemorySubAgentRecordPort();
  private final FixedContextBudgetPort budget = new FixedContextBudgetPort(65_536);
  private final InMemoryConversationPort conversation = new InMemoryConversationPort();
  private final FakeSessionCatalogPort sessions = new FakeSessionCatalogPort();
  private final ContextMeter meter =
      new ContextMeter(budget, new ContextPolicy(0.8, 0.25, 4.0));
  private final TurnApplicationMapper turnMapper =
      Mappers.getMapper(TurnApplicationMapper.class);
  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final SystemPromptBuilder prompt = new SystemPromptBuilder(new FakeInstructionsPort(),
      memory.catalog(), new InMemorySkillCatalogPort().catalog(),
      new InMemoryKnowledgeCatalogPort().catalog(), criteria -> List.of(),
      new PromptPolicy(8000, 4000, 4000, 4000));
  private final RunSubAgentService service = service(2);

  @BeforeEach
  void setUp() {
    define("reviewer", "ollama", MODEL, null);
    define("planner", "ollama", MODEL, PermissionMode.PLAN);
    define("claude", ENGINE.value(), CLAUDE, null);
    define("weak", "ollama", FakeModelCatalogPort.CODELLAMA.name(), null);
    define("lost", "ollama", "gone:1b", null);
    agents.addBroken("broken", "not YAML");
  }

  @Test
  void agentTurn_ModelCallsAnAgent_GetsItsAnswerAndKeepsTheHistoriesApart() {
    // Arrange
    chatModel.thenCall(call("reviewer: Check Calc.java"))
        .thenCall(new ToolCall("r1", "read_file", "Calc.java"))
        .thenAnswer(new ChatChunk.Content("No mistakes"))
        .thenAnswer(new ChatChunk.Content("The reviewer found nothing"));
    ToolCallGuard guard =
        new ToolCallGuard(tools, inspector, settings, user, cancellation, service,
            agents.creator(), new AgentParallelLimit(4));
    InMemorySessionSettingsPort switches = new InMemorySessionSettingsPort();
    ToolLoop chat = new ToolLoop(conversation,
        new SessionRegistrar(sessions, switches, switches, Clock.systemUTC()), chatModel, guard,
        output, new ConversationCompactor(conversation, chatModel, meter), prompt, cancellation,
        new AgentPolicy(4, 2), turnMapper);
    ToolTurn turn = new ToolTurn(sessionId, CWD, ProviderId.OLLAMA, MODEL,
        "Let reviewer check the secret plan", false, true, true, "", false, PromptMode.AGENT,
        PermissionMode.AUTO, null);

    // Act
    chat.run(turn, List.of(agents.tool().spec(CWD).orElseThrow()));

    // Assert
    assertThat(chatModel.requests()).hasSize(4);
    assertThat(chatModel.requests().get(1)).satisfies(request -> {
      assertThat(request.messages()).extracting(ChatMessage::content).last()
          .isEqualTo("Check Calc.java");
      assertThat(request.messages().toString()).contains("You are reviewer")
          .doesNotContain("secret plan");
      assertThat(request.tools()).extracting(ToolSpec::name)
          .containsExactly("read_file", "write_file", "run_command", "agent_run");
    });
    assertThat(output.toolResults()).singleElement().satisfies(result -> {
      assertThat(result.error()).isFalse();
      assertThat(result.output()).startsWith("No mistakes\n\n[reviewer: ")
          .contains("prompt tokens");
    });
    assertThat(conversation.history(sessionId)).hasSize(4);
    assertThat(sessions.list(CWD)).hasSize(1);
    assertThat(output.results()).hasSize(1);
    assertThat(output.content()).containsExactly("The reviewer found nothing");
    RecordingTurnOutputPort work =
        output.subAgents().get(new SubAgentCall("call-1", null, "reviewer"));
    assertThat(work.toolCalls()).extracting(ToolCall::name).containsExactly("read_file");
    assertThat(work.content()).containsExactly("No mistakes");
  }

  @Test
  void execute_AgentThatCannotRun_TellsTheModelWhy() {
    // Act & Assert
    assertFails("no arguments", "needs the arguments agent and task");
    assertFails("nobody: x",
        "There is no agent nobody", "Available agents: claude, lost, planner, reviewer, weak");
    assertFails("broken: x", "There is no agent broken or its file has mistakes");
    assertFails("weak: x", "codellama:7b-instruct of the agent cannot call tools");
    assertFails("lost: x", "has no model gone:1b");
    budget.setContextLength(10);
    assertFails("reviewer: x", "The prompt of the agent takes about");
    assertThat(chatModel.requests()).isEmpty();
  }

  @Test
  void canRun_OnlyAgentsWithoutMistakes() {
    // Act & Assert
    assertThat(canRun("reviewer: x")).isTrue();
    assertThat(canRun("broken: x")).isFalse();
    assertThat(canRun("nobody: x")).isFalse();
    assertThat(canRun("no arguments")).isFalse();
  }

  @Test
  void execute_ProviderFails_IsAFailedResult() {
    // Arrange
    chatModel.failWith(new IllegalStateException("connection refused"));

    // Act & Assert
    assertFails("reviewer: x", "The agent reviewer failed: connection refused");
  }

  @Test
  void execute_AgentWithoutAnEnd_StopsAtTheLimitOfSteps() {
    // Arrange
    for (int i = 0; i < 3; i++) {
      chatModel.thenCall(new ToolCall("r" + i, "read_file", "a"));
    }

    // Act & Assert
    assertFails("reviewer: x", "The agent reviewer failed: ");
    assertThat(chatModel.requests()).hasSize(3);
  }

  @Test
  void execute_EmptyAnswers_RemindsOnceAndFails() {
    // Arrange
    chatModel.thenAnswer(new ChatChunk.Content("")).thenAnswer(new ChatChunk.Content(" "));

    // Act & Assert
    assertFails("reviewer: x", "gave an empty answer, even after a reminder");
    assertThat(chatModel.requests()).hasSize(2);
  }

  @Test
  void execute_AnswerCutShort_IsAFailedResultWithThePart() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("Half")).endWith(TurnStatus.INTERRUPTED);

    // Act & Assert
    assertFails("reviewer: x", "broke off before its end:\nHalf");
  }

  @Test
  void execute_ManualMode_AsksInTheChatWithTheNameOfTheAgent() {
    // Arrange
    user.answer(ApprovalDecision.reject("no"));
    chatModel.thenCall(new ToolCall("w1", "write_file", "a"))
        .thenAnswer(new ChatChunk.Content("ok"));

    // Act
    execute("reviewer: x", PermissionMode.MANUAL);

    // Assert
    assertThat(user.requests()).singleElement().satisfies(request -> {
      assertThat(request.sessionId()).isEqualTo(sessionId);
      assertThat(request.call().id()).isEqualTo("w1");
      assertThat(request.agent()).isEqualTo(new SubAgentCall("call-1", null, "reviewer"));
    });
    assertThat(tools.executed()).isEmpty();
  }

  @Test
  void execute_AgentInPlanMode_OnlyReadsInAnAutoChat() {
    // Arrange
    chatModel.thenCall(new ToolCall("w1", "write_file", "a"),
        new ToolCall("r1", "read_file", "a")).thenAnswer(new ChatChunk.Content("ok"));

    // Act
    ToolResult result = execute("planner: x", PermissionMode.AUTO);

    // Assert
    assertThat(result.error()).isFalse();
    assertThat(tools.executed()).extracting(ToolCall::name).containsExactly("read_file");
    assertThat(user.requests()).isEmpty();
  }

  @Test
  void execute_AgentOnClaudeCode_RunsInTheEngineAndClosesItsSession() {
    // Arrange
    engine.answer("Done", null);

    // Act
    ToolResult result = execute("claude: Check", PermissionMode.AUTO);

    // Assert
    assertThat(result.output()).startsWith("Done\n\n[claude: ");
    assertThat(engine.requests()).singleElement().satisfies(request -> {
      assertThat(request.text()).isEqualTo("Check");
      assertThat(request.sessionId()).isNotEqualTo(sessionId);
      assertThat(engine.closed()).containsExactly(request.sessionId());
    });
  }

  @Test
  void execute_AgentWithAToolCall_RecordsItsWorkForTheChat() {
    // Arrange
    ToolCall read = new ToolCall("r1", "read_file", "a");
    chatModel.thenCall(read)
        .thenAnswer(new ChatChunk.Thinking("Looks fine"), new ChatChunk.Content("Done"));
    ToolCall call = call("reviewer: Check a");

    // Act
    service.execute(new RunSubAgentCommand(sessionId, CWD, PermissionMode.AUTO, call,
        new AgentSeat(new AgentTree(1))));

    // Assert
    List<TranscriptEntry> work = records.read(sessionId, call.id());
    assertThat(work).filteredOn(TranscriptEntry.Message.class::isInstance)
        .extracting(entry -> ((TranscriptEntry.Message) entry).message().role())
        .containsExactly(Role.USER, Role.ASSISTANT, Role.TOOL_RESULT, Role.ASSISTANT);
    assertThat(work.getFirst()).isEqualTo(
        new TranscriptEntry.Message(new ChatMessage(Role.USER, "Check a")));
    assertThat(work).contains(new TranscriptEntry.Thinking("Looks fine"));
    assertThat(conversation.history(sessionId)).isEmpty();
  }

  @Test
  void execute_CancelledBeforeTheStart_AsksNoModel() {
    // Arrange
    cancellation.request();

    // Act & Assert
    assertFails("reviewer: x", "Cancelled by the user");
    assertThat(chatModel.requests()).isEmpty();
  }

  @Test
  void execute_CancelledDuringTheAnswer_InterruptsTheEngineOfTheAgent() {
    // Arrange
    CancelTurnService cancel = new CancelTurnService(chatModel, cancellation, engine);
    engine.cancelBeforeCalls(() -> cancel.execute(new CancelTurnCommand(sessionId)))
        .thenCall(new ToolCall("r1", "read_file", "a")).status(TurnStatus.CANCELLED)
        .answer("Half", null);

    // Act & Assert
    assertFails("claude: x", "Cancelled by the user");
    assertThat(engine.cancelled())
        .containsExactly(engine.requests().getFirst().sessionId(), sessionId);
    assertThat(tools.executed()).isEmpty();
  }

  @Test
  @Timeout(10)
  void execute_CancelledDuringAQuestion_WithdrawsIt() {
    // Arrange
    CompletableFuture<ApprovalDecision> question = new CompletableFuture<>();
    user.answer(question);
    chatModel.thenCall(new ToolCall("w1", "write_file", "a"));
    CompletableFuture.delayedExecutor(50, TimeUnit.MILLISECONDS)
        .execute(cancellation::request);

    // Act
    ToolResult result = execute("reviewer: x", PermissionMode.MANUAL);

    // Assert
    assertThat(result.output()).isEqualTo("Cancelled by the user");
    assertThat(question).isCancelled();
    assertThat(tools.executed()).isEmpty();
  }

  private RunSubAgentService service(int maxDepth) {
    return new RunSubAgentService(agents.tool(),
        new AgentTurns(inspector, settings, chatModel, engine, new FakeProviderCatalogPort(
            FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE), meter, prompt,
            new AgentPolicy(3, 2), Clock.systemUTC(), turnMapper),
        new FakeModelCatalogPort(FakeModelCatalogPort.QWEN, FakeModelCatalogPort.CODELLAMA)
            .withModels(ENGINE, FakeModelCatalogPort.CLAUDE),
        tools, inspector, user, engine, output, cancellation, records,
        Mappers.getMapper(AgentApplicationMapper.class), maxDepth);
  }

  @Test
  void execute_AgentCallsAnother_AsksInTheChatWithBothCallsAndRecordsBoth() {
    // Arrange
    chatModel.thenCall(new ToolCall("n1", "agent_run", "claude: y"))
        .thenAnswer(new ChatChunk.Content("Together"));
    engine.thenCall(new ToolCall("w1", "write_file", "a")).answer("Part", null);

    // Act
    ToolResult result = execute("reviewer: x", PermissionMode.MANUAL);

    // Assert
    assertThat(result.output()).startsWith("Together");
    // The agent is not asked about, only its change.
    assertThat(user.requests()).singleElement().satisfies(request -> {
      assertThat(request.sessionId()).isEqualTo(sessionId);
      assertThat(request.call().id()).isEqualTo("w1");
      assertThat(request.agent()).isEqualTo(new SubAgentCall("n1", "call-1", "claude"));
    });
    assertThat(records.read(sessionId, "call-1")).isNotEmpty();
    assertThat(records.read(sessionId, "n1")).first()
        .isEqualTo(new TranscriptEntry.Message(new ChatMessage(Role.USER, "y")));
    assertThat(output.subAgents().get(new SubAgentCall("call-1", null, "reviewer")).subAgents())
        .containsOnlyKeys(new SubAgentCall("n1", "call-1", "claude"));
  }

  @Test
  void execute_AgentCallsItself_StopsAtTheLimitOfTheDepth() {
    // Arrange
    chatModel.thenCall(new ToolCall("n1", "agent_run", "reviewer: y"))
        .thenCall(new ToolCall("n2", "agent_run", "reviewer: z"))
        .thenAnswer(new ChatChunk.Content("inner")).thenAnswer(new ChatChunk.Content("outer"));

    // Act
    ToolResult result = execute("reviewer: x", PermissionMode.AUTO);

    // Assert
    assertThat(result.output()).startsWith("outer");
    assertThat(chatModel.requests()).extracting(request -> request.tools().stream()
        .anyMatch(tool -> "agent_run".equals(tool.name())))
        .containsExactly(true, false, false, true);
    assertThat(records.read(sessionId, "n2")).isEmpty();
  }

  @Test
  void execute_DepthOfOne_OffersNoAgents() {
    // Arrange
    chatModel.thenAnswer(new ChatChunk.Content("ok"));

    // Act
    service(1).execute(new RunSubAgentCommand(sessionId, CWD, PermissionMode.AUTO,
        call("reviewer: x"), new AgentSeat(new AgentTree(1))));

    // Assert
    assertThat(chatModel.requests().getFirst().tools()).extracting(ToolSpec::name)
        .doesNotContain("agent_run");
  }

  @Test
  void execute_AgentInPlanModeCallsAnother_KeepsItFromChanges() {
    // Arrange
    chatModel.thenCall(new ToolCall("n1", "agent_run", "reviewer: y"))
        .thenCall(new ToolCall("w1", "write_file", "a"))
        .thenAnswer(new ChatChunk.Content("inner")).thenAnswer(new ChatChunk.Content("outer"));

    // Act
    execute("planner: x", PermissionMode.AUTO);

    // Assert
    assertThat(chatModel.requests()).hasSize(4);
    assertThat(tools.executed()).isEmpty();
    assertThat(user.requests()).isEmpty();
  }

  @Test
  void execute_AgentWithMemory_GetsOnlyItsOwnEntriesAndTheMemoryTools() {
    // Arrange
    remembering("lead", MemoryScope.GLOBAL);
    remember("shared fact", null);
    remember("own fact", "lead");
    remember("foreign fact", "reviewer");
    chatModel.thenAnswer(new ChatChunk.Content("ok")).thenAnswer(new ChatChunk.Content("ok"));

    // Act
    execute("lead: x", PermissionMode.PLAN);
    execute("reviewer: x", PermissionMode.AUTO);

    // Assert
    assertThat(systemPrompt(0)).contains("# Memory", "own fact", "yours alone")
        .doesNotContain("shared fact", "foreign fact");
    assertThat(chatModel.requests().getFirst().tools()).extracting(ToolSpec::name)
        .contains("memory_save", "memory_forget");
    assertThat(systemPrompt(1)).doesNotContain("# Memory", "fact");
    assertThat(chatModel.requests().getLast().tools()).extracting(ToolSpec::name)
        .doesNotContain("memory_save", "memory_forget");
  }

  @Test
  void execute_AgentWithProjectMemoryOutsideAProject_RunsWithoutMemory() {
    // Arrange
    remembering("lead", MemoryScope.PROJECT);
    chatModel.thenAnswer(new ChatChunk.Content("ok")).thenAnswer(new ChatChunk.Content("ok"));

    // Act
    ToolResult outside = service.execute(new RunSubAgentCommand(sessionId,
        FakeInstructionsPort.CHATS, PermissionMode.AUTO, call("lead: x"),
        new AgentSeat(new AgentTree(1))));
    execute("lead: x", PermissionMode.AUTO);

    // Assert
    assertThat(outside.error()).isFalse();
    assertThat(systemPrompt(0)).doesNotContain("# Memory");
    assertThat(chatModel.requests().getFirst().tools()).extracting(ToolSpec::name)
        .doesNotContain("memory_save", "memory_forget");
    assertThat(systemPrompt(1)).contains("# Memory", "No entries yet.");
  }

  private String systemPrompt(int request) {
    return chatModel.requests().get(request).messages().getFirst().content();
  }

  private void remember(String text, @Nullable String agent) {
    Instant now = Instant.parse("2026-12-24T10:00:00Z");
    memory.save(new MemoryEntry(
        MemoryId.newId(), MemoryScope.GLOBAL, null, text, now, now, agent));
  }

  private void remembering(String name, MemoryScope scope) {
    agents.save(new AgentDefinition(name, "Does " + name, "ollama", MODEL, false, List.of(),
        "You are " + name + ".", null, scope, Map.of()), null, null);
  }

  private boolean canRun(String arguments) {
    return service.canRun(
        new RunSubAgentCommand(sessionId, CWD, PermissionMode.AUTO, call(arguments),
            new AgentSeat(new AgentTree(1))));
  }

  private void assertFails(String arguments, String... parts) {
    ToolResult result = execute(arguments, PermissionMode.AUTO);
    assertThat(result.error()).isTrue();
    assertThat(result.output()).contains(parts);
  }

  private ToolResult execute(String arguments, PermissionMode mode) {
    return service.execute(new RunSubAgentCommand(sessionId, CWD, mode, call(arguments),
        new AgentSeat(new AgentTree(1))));
  }

  private static ToolCall call(String arguments) {
    return new ToolCall("call-1", "agent_run", arguments);
  }

  private void define(String name, String provider, String model,
      @Nullable PermissionMode mode) {
    agents.save(new AgentDefinition(name, "Does " + name, provider, model, false, List.of(),
        "You are " + name + ".", mode, null, Map.of()), null, null);
  }
}
