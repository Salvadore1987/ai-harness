package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.exception.AgentLimitExceededException;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeChatModelPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeToolCallInspectorPort;
import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentMemory;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.FileLocation;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.NodeResult;
import dev.localllm.harness.application.model.NodeVisit;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SubAgentCall;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NodeExecutorTest {

  private static final Path CWD = Path.of("/work/project");
  private static final String OUTCOME = "workflow_outcome";

  private final SessionId sessionId = SessionId.newId();
  private final FakeChatModelPort chatModel = new FakeChatModelPort();
  private final FakeAgentEnginePort engine = new FakeAgentEnginePort();
  private final FakeToolExecutorPort registry =
      new FakeToolExecutorPort("read_file", "write_file", "run_command", "save_answer",
          "knowledge_search", "memory_save", "memory_forget");
  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final FakeToolCallInspectorPort inspector = new FakeToolCallInspectorPort();
  private final InMemoryPermissionSettingsPort settings = new InMemoryPermissionSettingsPort();
  private final FakeInstructionsPort instructions = new FakeInstructionsPort();
  private final FixedContextBudgetPort budget = new FixedContextBudgetPort(65_536);
  private final InMemoryKnowledgeCatalogPort knowledge = new InMemoryKnowledgeCatalogPort();
  private final InMemorySkillCatalogPort skills = new InMemorySkillCatalogPort();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final TurnCancellation cancellation = new TurnCancellation().forSingleTurn();
  private final NodeExecutor executor = WorkflowFixtures.nodeExecutor(
      new AgentTurns(inspector, settings,
          chatModel,
          engine,
          new FakeProviderCatalogPort(
              FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE),
          new ContextMeter(budget, new ContextPolicy(0.8, 0.25, 4.0)),
          new SystemPromptBuilder(instructions, memory.catalog(),
              skills.catalog(), knowledge.catalog(),
              criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)),
          new AgentPolicy(4, 2),
          Clock.systemUTC(),
          Mappers.getMapper(TurnApplicationMapper.class)),
          registry, agents);

  @Test
  void execute_SingleOutcome_OffersOnlyTheToolsOfTheNodeAndTakesTheOutcome() {
    // Arrange
    instructions.withProject(CWD, "Project rule");
    chatModel.thenAnswer(new ChatChunk.Content("The plan"));

    // Act
    NodeResult result = execute(node("ollama", List.of("done"), "read_file"),
        Map.of("input", "Fix {{plan}}"));

    // Assert
    assertThat(result.answer()).isEqualTo("The plan");
    assertThat(result.outcome()).isEqualTo("done");
    assertThat(result.usage()).isEqualTo(new TokenUsage(12, 34));
    assertThat(chatModel.requests()).singleElement().satisfies(request -> {
      assertThat(request.tools()).extracting(ToolSpec::name).containsExactly("read_file");
      assertThat(request.messages()).hasSize(2);
      assertThat(request.messages().getFirst().content())
          .startsWith("You are a coding assistant").contains("Project rule")
          .doesNotContain("save_answer", "# Memory");
      assertThat(request.messages().getLast().content()).isEqualTo("Task: Fix {{plan}}");
    });
  }

  @Test
  void execute_KnowledgeCollections_AreInThePromptOnlyWithTheSearchTool() {
    // Arrange
    knowledge.global("docs", true);
    chatModel.respondWith(new ChatChunk.Content("ok"));

    // Act
    execute(node("ollama", List.of("done"), "knowledge_search"), Map.of());
    execute(node("ollama", List.of("done"), "read_file"), Map.of());

    // Assert
    assertThat(chatModel.requests()).extracting(
        request -> request.messages().getFirst().content().contains("# Knowledge"))
        .containsExactly(true, false);
  }

  @Test
  void execute_SeveralOutcomes_TakesTheLastChosenOne() {
    // Arrange
    chatModel.thenCall(outcome("approved")).thenCall(outcome("rework"))
        .thenAnswer(new ChatChunk.Content("Two mistakes"));

    // Act
    NodeResult result = execute(node("ollama", List.of("approved", "rework")), Map.of());

    // Assert
    assertThat(result.outcome()).isEqualTo("rework");
    assertThat(result.answer()).isEqualTo("Two mistakes");
    assertThat(registry.executed()).isEmpty();
    assertThat(chatModel.requests().getFirst().messages().getLast().content())
        .contains("workflow_outcome", "approved, rework");
    assertThat(chatModel.requests().getFirst().tools()).singleElement().satisfies(
        tool -> assertThat(tool.inputSchema()).contains("\"enum\":[\"approved\",\"rework\"]"));
  }

  @Test
  void execute_UnknownOutcome_IsRejectedWithTheChoices() {
    // Arrange
    chatModel.thenCall(outcome("maybe")).thenCall(outcome("approved"))
        .thenAnswer(new ChatChunk.Content("Fine"));

    // Act
    NodeResult result = execute(node("ollama", List.of("approved", "rework")), Map.of());

    // Assert
    assertThat(result.outcome()).isEqualTo("approved");
    assertThat(output.toolResults().getFirst().error()).isTrue();
    assertThat(output.toolResults().getFirst().output()).contains("approved, rework");
  }

  @Test
  void execute_NoOutcomeChosen_RemindsOnceInTheSameSession() {
    // Arrange
    chatModel.thenAnswer(new ChatChunk.Content("Looks good")).thenCall(outcome("approved"))
        .thenAnswer();

    // Act
    NodeResult result = execute(node("ollama", List.of("approved", "rework")), Map.of());

    // Assert
    assertThat(result.outcome()).isEqualTo("approved");
    assertThat(result.answer()).isEqualTo("Looks good");
    assertThat(result.usage().completionTokens()).isEqualTo(3 * 34);
    assertThat(chatModel.requests().get(1).messages()).extracting(ChatMessage::content)
        .contains("Looks good")
        .last().asString().startsWith("You have not chosen an outcome");
  }

  @Test
  void execute_NoOutcomeAfterTheReminder_Fails() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("Looks good"));

    // Act & Assert
    assertFails(node("ollama", List.of("approved", "rework")), Reason.OUTCOME_MISSING);
    assertThat(chatModel.requests()).hasSize(2);
  }

  @Test
  void execute_EmptyAnswer_RemindsOnceToFinishTheTask() {
    // Arrange
    chatModel.thenAnswer().thenAnswer(new ChatChunk.Content("Spec written"));

    // Act
    NodeResult result = execute(node("ollama", List.of("done")), Map.of());

    // Assert
    assertThat(result.outcome()).isEqualTo("done");
    assertThat(result.answer()).isEqualTo("Spec written");
    assertThat(chatModel.requests().get(1).messages()).extracting(ChatMessage::content)
        .last().asString().startsWith("You ended your turn without a result");
  }

  @Test
  void execute_EmptyAnswerAfterTheReminder_Fails() {
    // Arrange
    chatModel.respondWith();

    // Act & Assert
    assertFails(node("ollama", List.of("done")), Reason.EMPTY_ANSWER);
    assertThat(chatModel.requests()).hasSize(2);
  }

  @Test
  void execute_BrokenAnswer_Fails() {
    // Arrange
    chatModel.respondWith(new ChatChunk.Content("Half")).endWith(TurnStatus.INTERRUPTED);

    // Act & Assert
    assertFails(node("ollama", List.of("done")), Reason.ANSWER_CUT_SHORT);
  }

  @Test
  void execute_PromptOverTheWindow_FailsWithoutAskingTheModel() {
    // Arrange
    budget.setContextLength(1000);
    WorkflowNode node = node("ollama", List.of("done"));
    Map<String, String> values = Map.of("input", "a".repeat(4000));

    // Act & Assert
    assertThatThrownBy(() -> execute(node, values))
        .isInstanceOfSatisfying(WorkflowNodeFailedException.class, error ->
            assertThat(error.getReason()).isEqualTo(Reason.PROMPT_TOO_LONG))
        .hasMessageContaining("1000");
    assertThat(chatModel.requests()).isEmpty();
  }

  @Test
  void execute_ToolThatIsNotRegistered_Fails() {
    // Act & Assert
    assertFails(node("ollama", List.of("done"), "mcp__gone__tool"), Reason.UNKNOWN_TOOL);
    assertThat(chatModel.requests()).isEmpty();
  }

  @Test
  void execute_StepLimit_FailsWithTheLimit() {
    // Arrange
    for (int i = 0; i < 4; i++) {
      chatModel.thenCall(new ToolCall("c" + i, "read_file", "{}"));
    }
    WorkflowNode node = node("ollama", List.of("done"), "read_file");

    // Act & Assert
    assertThatThrownBy(() -> execute(node, Map.of()))
        .isInstanceOf(AgentLimitExceededException.class);
  }

  @Test
  void execute_CancelledBeforeItsStart_EndsWithoutAnOutcome() {
    // Arrange
    cancellation.request();

    // Act
    NodeResult result = execute(node("ollama", List.of("done")), Map.of());

    // Assert
    assertThat(result.outcome()).isNull();
    assertThat(chatModel.requests()).isEmpty();
  }

  @Test
  void execute_EditAndOrdinaryCommand_RunWithoutAQuestion() {
    // Arrange
    chatModel.thenCall(new ToolCall("c1", "write_file", "{}"),
        new ToolCall("c2", "run_command", "ls")).thenAnswer(new ChatChunk.Content("ok"));

    // Act
    execute(node("ollama", List.of("done"), "write_file", "run_command"), Map.of());

    // Assert
    assertThat(registry.executed()).hasSize(2);
    assertThat(registry.workingDirectories()).containsOnly(CWD);
  }

  @Test
  void execute_DangerousCommandAllowedByARule_IsRefusedAndTheNodeGoesOn() {
    // Arrange
    settings.withAllow("run_command(rm -rf build)").withAsk("run_command(rm *)");
    chatModel.thenCall(new ToolCall("c1", "run_command", "rm -rf build"))
        .thenAnswer(new ChatChunk.Content("ok"));

    // Act
    NodeResult result = execute(node("ollama", List.of("done"), "run_command"), Map.of());

    // Assert
    assertThat(registry.executed()).isEmpty();
    assertThat(output.toolResults()).singleElement().satisfies(refused ->
        assertThat(refused.output()).contains("needs the consent of the user"));
    assertThat(result.outcome()).isEqualTo("done");
  }

  @Test
  void execute_WriteOutsideTheProject_IsRefused() {
    // Arrange
    inspector.locate(FileLocation.OUTSIDE);
    chatModel.thenCall(new ToolCall("c1", "write_file", "{}"))
        .thenAnswer(new ChatChunk.Content("ok"));

    // Act
    execute(node("ollama", List.of("done"), "write_file"), Map.of());

    // Assert
    assertThat(registry.executed()).isEmpty();
  }

  @Test
  void execute_WriteToThePermissionSettings_IsRefused() {
    // Arrange
    inspector.locate(FileLocation.PERMISSION_SETTINGS);
    chatModel.thenCall(new ToolCall("c1", "write_file", "{}"))
        .thenAnswer(new ChatChunk.Content("ok"));

    // Act
    execute(node("ollama", List.of("done"), "write_file"), Map.of());

    // Assert
    assertThat(registry.executed()).isEmpty();
  }

  @Test
  void execute_EngineProvider_ChoosesThroughTheGatewayAndClosesTheSession() {
    // Arrange
    engine.thenCall(outcome("approved")).answer("Fine", null);

    // Act
    NodeResult result =
        execute(node("claude-code", List.of("approved", "rework"), "read_file"), Map.of());

    // Assert
    assertThat(result.outcome()).isEqualTo("approved");
    assertThat(result.answer()).isEqualTo("Fine");
    assertThat(engine.offeredTools().getFirst()).extracting(ToolSpec::name)
        .containsExactly("read_file", OUTCOME);
    assertThat(engine.requests()).singleElement().satisfies(request ->
        assertThat(request.systemPrompt()).doesNotContain("save_answer"));
    assertThat(engine.closed()).containsExactly(sessionId);
    assertThat(chatModel.requests()).isEmpty();
  }

  @Test
  void execute_EngineFails_ClosesTheSession() {
    // Arrange
    engine.failWith(new IllegalStateException("down"));
    WorkflowNode node = node("claude-code", List.of("done"));

    // Act & Assert
    assertThatThrownBy(() -> execute(node, Map.of())).isInstanceOf(IllegalStateException.class);
    assertThat(engine.closed()).containsExactly(sessionId);
  }

  @Test
  void execute_Agent_GetsItsRoleSkillsAndEveryToolButThoseOfTheChat() {
    // Arrange
    skills.global("review", "How to review", "Read the diff.");
    chatModel.thenAnswer(new ChatChunk.Content("ok"));

    // Act
    NodeResult result = execute(agent("ollama", null, "review"), List.of("done"));

    // Assert
    assertThat(result.outcome()).isEqualTo("done");
    assertThat(chatModel.requests()).singleElement().satisfies(request -> {
      assertThat(request.model()).isEqualTo("agent-model");
      assertThat(request.tools()).extracting(ToolSpec::name)
          .containsExactly("read_file", "write_file", "run_command", "knowledge_search");
      assertThat(request.messages().getFirst().content())
          .contains("You review code.", "Read the diff.").doesNotContain("save_answer");
    });
  }

  @Test
  void execute_AgentCallsAnother_RunsItWithoutAQuestionByTheRulesOfTheNode() {
    // Arrange
    agents.save(WorkflowFixtures.agentDefinition("researcher", null), null, null);
    chatModel.thenCall(new ToolCall("s1", "agent_run", "researcher: Look"))
        .thenCall(new ToolCall("c1", "run_command", "sudo reboot"),
            new ToolCall("r1", "read_file", "a"))
        .thenAnswer(new ChatChunk.Content("Found")).thenAnswer(new ChatChunk.Content("ok"));

    // Act
    NodeResult result = execute(agent("ollama", null), List.of("done"));

    // Assert
    assertThat(result.answer()).isEqualTo("ok");
    assertThat(output.toolResults()).singleElement()
        .satisfies(answer -> assertThat(answer.output()).startsWith("Found"));
    assertThat(registry.executed()).extracting(ToolCall::name).containsExactly("read_file");
    assertThat(output.subAgents().get(new SubAgentCall("s1", null, "researcher")).toolCalls())
        .hasSize(2);
  }

  @Test
  void execute_NodeWithoutAnAgent_IsOfferedNoAgents() {
    // Arrange
    agents.save(WorkflowFixtures.agentDefinition("researcher", null), null, null);
    chatModel.thenAnswer(new ChatChunk.Content("ok"));

    // Act
    execute(node("ollama", List.of("done"), "read_file"), Map.of());

    // Assert
    assertThat(chatModel.requests().getFirst().tools()).extracting(ToolSpec::name)
        .containsExactly("read_file");
  }

  @Test
  void execute_AgentInPlanMode_OnlyReadsButChoosesAnOutcome() {
    // Arrange
    chatModel.thenCall(new ToolCall("c1", "write_file", "{}"),
        new ToolCall("c2", "read_file", "{}")).thenCall(outcome("rework"))
        .thenAnswer(new ChatChunk.Content("Two mistakes"));

    // Act
    NodeResult result =
        execute(agent("ollama", PermissionMode.PLAN), List.of("approved", "rework"));

    // Assert
    assertThat(result.outcome()).isEqualTo("rework");
    assertThat(registry.executed()).extracting(ToolCall::name).containsExactly("read_file");
    assertThat(output.toolResults().getFirst().output()).contains("plan mode");
  }

  @Test
  void execute_AgentWhoseModeAsks_IsRefusedWithoutAQuestion() {
    // Arrange
    chatModel.thenCall(new ToolCall("c1", "run_command", "ls"))
        .thenAnswer(new ChatChunk.Content("ok"));

    // Act
    execute(agent("ollama", PermissionMode.MANUAL), List.of("done"));

    // Assert
    assertThat(registry.executed()).isEmpty();
    assertThat(output.toolResults().getFirst().output())
        .contains("needs the consent of the user");
  }

  @Test
  void execute_AgentWithADangerousCommand_IsRefusedAndTheNodeGoesOn() {
    // Arrange
    settings.withAsk("run_command(rm *)");
    chatModel.thenCall(new ToolCall("c1", "run_command", "rm -rf build"),
        new ToolCall("c2", "run_command", "ls")).thenAnswer(new ChatChunk.Content("ok"));

    // Act
    NodeResult result = execute(agent("ollama", PermissionMode.AUTO), List.of("done"));

    // Assert
    assertThat(registry.executed()).extracting(ToolCall::argumentsJson).containsExactly("ls");
    assertThat(result.outcome()).isEqualTo("done");
  }

  @Test
  void execute_AgentWithMemory_WorksWithItsOwnEntries() {
    // Arrange
    Instant now = Instant.parse("2026-12-24T10:00:00Z");
    memory.save(new MemoryEntry(
        MemoryId.newId(), MemoryScope.PROJECT, CWD, "own fact", now, now, "reviewer"));
    memory.save(new MemoryEntry(
        MemoryId.newId(), MemoryScope.GLOBAL, null, "shared fact", now, now, null));
    chatModel.thenCall(new ToolCall("m1", "memory_save", "new fact"))
        .thenAnswer(new ChatChunk.Content("ok"));

    // Act
    execute(new AgentDefinition("reviewer", "d", "ollama", "agent-model", false, List.of(),
        "You review code.", PermissionMode.PLAN, MemoryScope.PROJECT, Map.of()), List.of("done"));

    // Assert
    assertThat(chatModel.requests().getFirst().messages().getFirst().content())
        .contains("own fact").doesNotContain("shared fact");
    assertThat(registry.memories())
        .containsExactly(new AgentMemory("reviewer", MemoryScope.PROJECT));
  }

  private void assertFails(WorkflowNode node, Reason reason) {
    assertThatThrownBy(() -> execute(node, Map.of()))
        .isInstanceOfSatisfying(WorkflowNodeFailedException.class,
            error -> assertThat(error.getReason()).isEqualTo(reason));
  }

  private NodeResult execute(WorkflowNode node, Map<String, String> values) {
    return executor.execute(new NodeVisit(sessionId, CWD, node, null, values), output,
        cancellation);
  }

  private NodeResult execute(AgentDefinition agent, List<String> outcomes) {
    Map<String, List<String>> targets = new LinkedHashMap<>();
    outcomes.forEach(outcome -> targets.put(outcome, List.of("end")));
    return executor.execute(new NodeVisit(sessionId, CWD,
        WorkflowFixtures.agentNode(agent.name(), targets), agent, Map.of()), output, cancellation);
  }

  private static AgentDefinition agent(String provider, @Nullable PermissionMode mode,
      String... skillNames) {
    return new AgentDefinition("reviewer", "d", provider, "agent-model", false,
        List.of(skillNames), "You review code.", mode, null, Map.of());
  }

  private static ToolCall outcome(String name) {
    return new ToolCall("o-" + name, OUTCOME, name);
  }

  private static WorkflowNode node(String provider, List<String> outcomes, String... tools) {
    Map<String, List<String>> targets = new LinkedHashMap<>();
    outcomes.forEach(outcome -> targets.put(outcome, List.of("end")));
    return new WorkflowNode(WorkflowNodeType.AGENT, provider, "model", false, List.of(tools),
        "Task: {{input}}", targets, null, null, null);
  }
}
