package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import dev.localllm.harness.application.dto.command.RunSubAgentCommand;
import dev.localllm.harness.application.fixture.FakeApprovalPort;
import dev.localllm.harness.application.fixture.FakeSubAgents;
import dev.localllm.harness.application.fixture.FakeToolCallInspectorPort;
import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.ApprovalDecision;
import dev.localllm.harness.application.model.ApprovalReason;
import dev.localllm.harness.application.model.ApprovalRequest;
import dev.localllm.harness.application.model.FileLocation;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PermissionRule;
import dev.localllm.harness.application.model.PermissionRules;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

@Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ToolCallGuardTest {

  private static final Path CWD = Path.of("/work/project");

  private final FakeToolExecutorPort tools = new FakeToolExecutorPort();
  private final FakeToolCallInspectorPort inspector = new FakeToolCallInspectorPort();
  private final InMemoryPermissionSettingsPort settings = new InMemoryPermissionSettingsPort();
  private final FakeApprovalPort user = new FakeApprovalPort();
  private final TurnCancellation cancellation = new TurnCancellation();
  private final FakeSubAgents subAgents = new FakeSubAgents();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final ToolCallGuard guard =
      new ToolCallGuard(tools, inspector, settings, user, cancellation, subAgents,
          agents.creator(), new AgentParallelLimit(4));

  /** The table of ADR-015, one line per row. */
  @ParameterizedTest
  @CsvSource({
      "read_file,        BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "list_dir,         BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "glob,             BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "grep,             BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "skill,            BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "knowledge_search, BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "memory_save,      BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "memory_forget,    BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "chat_create,      BUILTIN, PROJECT, RUN,    RUN, RUN, RUN",
      "present_plan,     BUILTIN, PROJECT, ASK,    RUN, RUN, RUN",
      "present_plan,     MCP,     PROJECT, REFUSE, ASK, ASK, RUN",
      "write_file,       BUILTIN, PROJECT, REFUSE, ASK, RUN, RUN",
      "edit_file,        BUILTIN, PROJECT, REFUSE, ASK, RUN, RUN",
      "save_answer,      BUILTIN, PROJECT, REFUSE, ASK, RUN, RUN",
      "write_file,       BUILTIN, OUTSIDE, REFUSE, ASK, ASK, ASK",
      "write_file,       BUILTIN, PERMISSION_SETTINGS, REFUSE, ASK, ASK, ASK",
      "http_fetch,       BUILTIN, PROJECT, ASK,    ASK, ASK, RUN",
      "run_command,      BUILTIN, PROJECT, REFUSE, ASK, ASK, RUN",
      "new_tool,         BUILTIN, PROJECT, REFUSE, ASK, ASK, RUN",
      "browser_click,    MCP,     PROJECT, REFUSE, ASK, ASK, RUN",
      "read_file,        MCP,     PROJECT, REFUSE, ASK, ASK, RUN",
  })
  void execute_EveryMode_FollowsTheTable(String name, ToolSource source, FileLocation location,
      String plan, String manual, String acceptEdits, String auto) {
    // Arrange
    inspector.locate(location);

    // Act / Assert
    assertThat(outcome(PermissionMode.PLAN, name, source, "ls")).isEqualTo(plan);
    assertThat(outcome(PermissionMode.MANUAL, name, source, "ls")).isEqualTo(manual);
    assertThat(outcome(PermissionMode.ACCEPT_EDITS, name, source, "ls")).isEqualTo(acceptEdits);
    assertThat(outcome(PermissionMode.AUTO, name, source, "ls")).isEqualTo(auto);
  }

  @ParameterizedTest
  @CsvSource({"PLAN, REFUSE", "MANUAL, ASK", "ACCEPT_EDITS, ASK", "AUTO, ASK"})
  void execute_DangerousCommand_IsNeverRunUnasked(PermissionMode mode, String expected) {
    // Arrange
    settings.withAllow("run_command");

    // Act
    String outcome = outcome(mode, "run_command", ToolSource.BUILTIN, "rm -rf build");

    // Assert
    assertThat(outcome).isEqualTo(expected);
  }

  @Test
  void execute_AllowRule_RunsWithoutAQuestion() {
    // Arrange
    settings.withAllow("run_command(npm test*)", "http_fetch", "browser_click", "write_file");

    // Act / Assert
    assertThat(outcome(PermissionMode.MANUAL, "run_command", ToolSource.BUILTIN, "npm test"))
        .isEqualTo("RUN");
    assertThat(outcome(PermissionMode.MANUAL, "run_command", ToolSource.BUILTIN, "npm test; id"))
        .isEqualTo("ASK");
    assertThat(outcome(PermissionMode.PLAN, "http_fetch", ToolSource.BUILTIN, "{}"))
        .isEqualTo("RUN");
    assertThat(outcome(PermissionMode.MANUAL, "browser_click", ToolSource.MCP, "{}"))
        .isEqualTo("RUN");
    assertThat(outcome(PermissionMode.MANUAL, "write_file", ToolSource.BUILTIN, "{}"))
        .isEqualTo("RUN");
    assertThat(outcome(PermissionMode.PLAN, "run_command", ToolSource.BUILTIN, "npm test"))
        .isEqualTo("REFUSE");
  }

  @Test
  void execute_AllowRule_DoesNotCoverFilesOutsideOrTheSettings() {
    // Arrange
    settings.withAllow("write_file");

    // Act / Assert
    inspector.locate(FileLocation.OUTSIDE);
    assertThat(outcome(PermissionMode.AUTO, "write_file", ToolSource.BUILTIN, "{}"))
        .isEqualTo("ASK");
    inspector.locate(FileLocation.PERMISSION_SETTINGS);
    assertThat(outcome(PermissionMode.AUTO, "write_file", ToolSource.BUILTIN, "{}"))
        .isEqualTo("ASK");
    assertThat(user.requests()).extracting(ApprovalRequest::reason)
        .containsExactly(ApprovalReason.OUTSIDE_PROJECT, ApprovalReason.PERMISSION_SETTINGS);
  }

  @Test
  void execute_AlwaysAllow_StoresTheRuleAndDoesNotAskAgain() {
    // Arrange
    user.answer(ApprovalDecision.alwaysAllow());

    // Act
    String first = outcome(PermissionMode.MANUAL, "run_command", ToolSource.BUILTIN, "npm test");
    String second = outcome(PermissionMode.MANUAL, "run_command", ToolSource.BUILTIN, "npm test");

    // Assert
    assertThat(first).isEqualTo("ASK");
    assertThat(second).isEqualTo("RUN");
    assertThat(settings.load(CWD).allow())
        .containsExactly(PermissionRule.parse("run_command(npm test)"));
  }

  @Test
  void execute_AlwaysAllowWhereItIsNotOffered_RunsOnceAndStoresNothing() {
    // Arrange
    user.answer(ApprovalDecision.alwaysAllow());

    // Act
    execute(PermissionMode.AUTO, "run_command", ToolSource.BUILTIN, "sudo ls");

    // Assert
    assertThat(user.requests().getFirst().alwaysRule()).isNull();
    assertThat(tools.executed()).hasSize(1);
    assertThat(settings.load(CWD).allow()).isEmpty();
  }

  @Test
  void execute_Rejected_TellsTheModelTheComment() {
    // Arrange
    user.answer(ApprovalDecision.reject("Use Gradle"));

    // Act
    ToolResult result =
        execute(PermissionMode.MANUAL, "run_command", ToolSource.BUILTIN, "mvn test");

    // Assert
    assertThat(tools.executed()).isEmpty();
    assertThat(result.error()).isTrue();
    assertThat(result.output()).contains("rejected").endsWith("Use Gradle");
  }

  @Test
  void execute_QuestionFails_DoesNotRunTheCall() {
    // Arrange
    user.answer(CompletableFuture.failedFuture(new IllegalStateException("closed")));

    // Act
    ToolResult result = execute(PermissionMode.MANUAL, "run_command", ToolSource.BUILTIN, "ls");

    // Assert
    assertThat(tools.executed()).isEmpty();
    assertThat(result.error()).isTrue();
  }

  @Test
  void execute_CancelledDuringTheQuestion_WithdrawsItAndDoesNotRunTheCall() {
    // Arrange
    CompletableFuture<ApprovalDecision> answer = new CompletableFuture<>();
    user.answer(answer);
    CompletableFuture<ToolResult> result = executeInBackground("ls");
    awaitQuestions(1);

    // Act
    cancellation.request();

    // Assert
    assertThat(result).succeedsWithin(Duration.ofSeconds(5))
        .satisfies(rejected -> assertThat(rejected.output()).startsWith("Cancelled"));
    assertThat(answer).isCancelled();
    assertThat(tools.executed()).isEmpty();
  }

  @Test
  void execute_InterruptedDuringTheQuestion_WithdrawsIt() throws InterruptedException {
    // Arrange
    CompletableFuture<ApprovalDecision> answer = new CompletableFuture<>();
    user.answer(answer);
    Thread call = Thread.ofVirtual().start(() ->
        execute(PermissionMode.MANUAL, "run_command", ToolSource.BUILTIN, "ls"));
    awaitQuestions(1);

    // Act
    call.interrupt();
    call.join();

    // Assert
    assertThat(answer).isCancelled();
    assertThat(tools.executed()).isEmpty();
  }

  @Test
  void execute_ParallelCalls_AskOneAtATimeAndReuseTheStoredAnswer() {
    // Arrange
    CompletableFuture<ApprovalDecision> answer = new CompletableFuture<>();
    user.answer(answer);
    CompletableFuture<ToolResult> first = executeInBackground("npm test");
    awaitQuestions(1);
    CompletableFuture<ToolResult> second = executeInBackground("npm test");

    // Act
    answer.complete(ApprovalDecision.alwaysAllow());

    // Assert
    assertThat(first).succeedsWithin(Duration.ofSeconds(5));
    assertThat(second).succeedsWithin(Duration.ofSeconds(5));
    assertThat(user.requests()).hasSize(1);
    assertThat(tools.executed()).hasSize(2);
  }

  @Test
  void execute_PlanApproved_MovesTheRestOfTheTurnToTheChosenMode() {
    // Arrange
    ToolTurn edits = turn(PermissionMode.PLAN);
    ToolTurn manual = turn(PermissionMode.PLAN);
    user.answer(ApprovalDecision.alwaysAllow()).answer(ApprovalDecision.allow());

    // Act
    ToolResult approved = execute(edits, "present_plan", "1. Write a file");
    ToolResult written = execute(edits, "write_file", "{}");
    execute(manual, "present_plan", "1. Write a file");
    execute(manual, "write_file", "{}");

    // Assert
    assertThat(approved.error()).isFalse();
    assertThat(written.error()).isFalse();
    assertThat(user.requests()).extracting(ApprovalRequest::reason)
        .containsExactly(ApprovalReason.PLAN, ApprovalReason.PLAN, ApprovalReason.MODE);
  }

  @Test
  void execute_EditsAllowed_AsksNoMoreAboutEditsOfTheProjectInThisTurnOnly() {
    // Arrange
    ToolTurn turn = turn(PermissionMode.MANUAL);
    user.answer(ApprovalDecision.allowEdits());

    // Act
    execute(turn, "write_file", "{}");
    execute(turn, "edit_file", "{}");
    execute(turn, "run_command", "ls");
    inspector.locate(FileLocation.OUTSIDE);
    execute(turn, "write_file", "{}");
    inspector.locate(FileLocation.PERMISSION_SETTINGS);
    execute(turn, "write_file", "{}");
    inspector.locate(FileLocation.PROJECT);
    execute(turn(PermissionMode.MANUAL), "write_file", "{}");

    // Assert
    assertThat(user.requests()).extracting(request -> request.call().name(),
        ApprovalRequest::reason).containsExactly(
            tuple("write_file", ApprovalReason.MODE),
            tuple("run_command", ApprovalReason.MODE),
            tuple("write_file", ApprovalReason.OUTSIDE_PROJECT),
            tuple("write_file", ApprovalReason.PERMISSION_SETTINGS),
            tuple("write_file", ApprovalReason.MODE));
    assertThat(settings.load(CWD).allow()).isEmpty();
  }

  @Test
  void execute_EditsAllowedWhereItIsNotOffered_RunsOnlyThisCall() {
    // Arrange
    ToolTurn turn = turn(PermissionMode.MANUAL);
    user.answer(ApprovalDecision.allowEdits());

    // Act
    execute(turn, "run_command", "ls && id");
    execute(turn, "write_file", "{}");

    // Assert
    assertThat(user.requests()).hasSize(2);
  }

  @Test
  void execute_PlanApproved_NextPlanTurnWithTheSameMessageIsStillReadOnly() {
    // Arrange
    ToolTurn turn = turn(PermissionMode.PLAN);
    ToolTurn same = new ToolTurn(turn.sessionId(), CWD, turn.provider(), turn.model(),
        turn.text(), false, false, false, "", false, turn.mode(), PermissionMode.PLAN, null);
    execute(turn, "present_plan", "1. Write a file");

    // Act
    ToolResult result = execute(same, "write_file", "{}");

    // Assert
    assertThat(result.error()).isTrue();
  }

  @Test
  void execute_AgentInPlanMode_IsRefusedWithoutPresentPlan() {
    // Arrange
    AgentProfile profile = new AgentProfile("ollama", "m", false, null, List.of(), "Role", null,
        PermissionMode.PLAN, null);
    ToolTurn turn = new ToolTurn(SessionId.newId(), CWD, ProviderId.OLLAMA, "m", "Hi", false,
        false, false, "", false, PromptMode.AGENT, PermissionMode.PLAN, profile);

    // Act
    ToolResult agent = execute(turn, "write_file", "{}");
    ToolResult chat = execute(turn(PermissionMode.PLAN), "write_file", "{}");

    // Assert
    assertThat(agent.error()).isTrue();
    assertThat(agent.output()).contains("plan mode").doesNotContain("present_plan");
    assertThat(chat.output()).contains("present_plan");
  }

  @ParameterizedTest
  @EnumSource(PermissionMode.class)
  void execute_OutcomeOfANode_RunsInEveryModeWithoutAQuestion(PermissionMode mode) {
    // Act
    ToolResult result = execute(turn(mode), NodeTools.OUTCOME_TOOL, "{}");

    // Assert
    assertThat(result.error()).isFalse();
  }

  @Test
  void execute_AgentRunAfterAnApprovedPlan_StartsTheAgentInTheChosenMode() {
    // Arrange
    ToolTurn turn = agentTurn(PermissionMode.PLAN, "Let reviewer check", false);
    user.answer(ApprovalDecision.alwaysAllow());

    // Act
    runAgent(turn, "reviewer: check");
    execute(turn, "present_plan", "1. Write");
    runAgent(turn, "reviewer: check");

    // Assert
    assertThat(subAgents.started()).extracting(RunSubAgentCommand::permissionMode)
        .containsExactly(PermissionMode.PLAN, PermissionMode.ACCEPT_EDITS);
    assertThat(user.requests()).hasSize(1);
  }

  @ParameterizedTest
  @EnumSource(PermissionMode.class)
  void execute_AgentTheModelChose_AsksInEveryModeUnlessAutostartIsOn(PermissionMode mode) {
    // Arrange
    settings.allow(CWD, PermissionRules.exactRule("agent_run", null));

    // Act
    runAgent(agentTurn(mode, "Check the code", false), "reviewer: check");
    runAgent(agentTurn(mode, "Check the code", true), "reviewer: check");

    // Assert
    assertThat(subAgents.started()).hasSize(2);
    assertThat(user.requests()).singleElement().satisfies(request -> {
      assertThat(request.reason()).isEqualTo(ApprovalReason.AGENT_RUN);
      assertThat(request.alwaysRule()).isNull();
    });
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      reviewer, check it                | true
      Пусть reviewer проверит           | true
      Ask «reviewer».                   | true
      Пусть @reviewer: проверит         | true
      Ask the reviewers                 | false
      Ask java-reviewer                 | false
      Ask reviewer-2                    | false
      Ask Reviewer                      | false
      Read @.harness/agents/reviewer.md | false
      Read reviewer.md                  | false
      Read reviewer/notes               | false
      /reviewer notes                   | false
      """)
  void execute_AgentRun_StartsWithoutAQuestionOnlyIfItsNameIsAWordOfTheUser(String text,
      boolean named) {
    // Act
    runAgent(agentTurn(PermissionMode.AUTO, text, false), "reviewer: check");

    // Assert
    assertThat(user.requests()).hasSize(named ? 0 : 1);
  }

  @Test
  void execute_AgentRejectedOrNobodyToAsk_IsNotStartedAndTheModelIsTold() {
    // Arrange
    ToolTurn turn = agentTurn(PermissionMode.AUTO, "Check", false);
    user.answer(ApprovalDecision.reject("do it yourself"))
        .answer(CompletableFuture.failedFuture(new IllegalStateException("no terminal")));

    // Act
    ToolResult rejected = runAgent(turn, "reviewer: check");
    ToolResult notAsked = runAgent(turn, "reviewer: check");

    // Assert
    assertThat(rejected.error()).isTrue();
    assertThat(rejected.output()).contains("rejected").endsWith("do it yourself");
    assertThat(notAsked.error()).isTrue();
    assertThat(notAsked.output()).contains("could not be asked");
    assertThat(subAgents.started()).isEmpty();
  }

  @Test
  void execute_AgentThatCannotRun_IsReportedWithoutAQuestion() {
    // Act
    runAgent(agentTurn(PermissionMode.AUTO, "Check", false), "unknown: check");

    // Assert
    assertThat(user.requests()).isEmpty();
    assertThat(subAgents.started()).hasSize(1);
  }

  @Test
  void execute_PlanRejected_StaysInPlanModeAndTellsTheComment() {
    // Arrange
    ToolTurn turn = turn(PermissionMode.PLAN);
    user.answer(ApprovalDecision.reject("Add tests"));

    // Act
    ToolResult rejected = execute(turn, "present_plan", "1. Write a file");
    ToolResult written = execute(turn, "write_file", "{}");

    // Assert
    assertThat(rejected.error()).isTrue();
    assertThat(rejected.output()).contains("present_plan again").endsWith("Add tests");
    assertThat(written.output()).contains("plan mode");
    assertThat(tools.executed()).isEmpty();
  }

  @Test
  void execute_EmptyPlan_IsNotShownAndDoesNotLeavePlanMode() {
    // Arrange
    ToolTurn turn = turn(PermissionMode.PLAN);

    // Act
    execute(turn, "present_plan", " ");
    ToolResult written = execute(turn, "write_file", "{}");

    // Assert
    assertThat(user.requests()).isEmpty();
    assertThat(written.error()).isTrue();
  }

  @Test
  void execute_PlanWithNobodyToAsk_AsksForThePlanAsText() {
    // Arrange
    user.answer(CompletableFuture.failedFuture(new IllegalStateException("no terminal")));

    // Act
    ToolResult result = execute(turn(PermissionMode.PLAN), "present_plan", "1. Write a file");

    // Assert
    assertThat(result.error()).isTrue();
    assertThat(result.output()).contains("Write the plan as your answer");
  }

  private CompletableFuture<ToolResult> executeInBackground(String command) {
    CompletableFuture<ToolResult> result = new CompletableFuture<>();
    Thread.ofVirtual().start(() -> result.complete(
        execute(PermissionMode.MANUAL, "run_command", ToolSource.BUILTIN, command)));
    return result;
  }

  private void awaitQuestions(int count) {
    while (user.requests().size() < count) {
      Thread.onSpinWait();
    }
  }

  private String outcome(PermissionMode mode, String name, ToolSource source, String arguments) {
    int asked = user.requests().size();
    ToolResult result = execute(mode, name, source, arguments);
    if (user.requests().size() > asked) {
      return "ASK";
    }
    return result.error() ? "REFUSE" : "RUN";
  }

  private ToolResult execute(PermissionMode mode, String name, ToolSource source,
      String arguments) {
    return guard.execute(turn(mode), new ToolSpec(name, "", "{}", source, null),
        new ToolCall("c1", name, arguments));
  }

  private ToolResult execute(ToolTurn turn, String name, String arguments) {
    return guard.execute(turn, new ToolSpec(name, "", "{}", ToolSource.BUILTIN, null),
        new ToolCall("c1", name, arguments));
  }

  private static ToolTurn turn(PermissionMode mode) {
    return new ToolTurn(SessionId.newId(), CWD, ProviderId.OLLAMA, "qwen3.5:27b", "Hi",
        false, false, false, "", false, PromptMode.AGENT, mode, null);
  }

  private ToolResult runAgent(ToolTurn turn, String arguments) {
    return execute(turn, "agent_run", arguments);
  }

  private static ToolTurn agentTurn(PermissionMode mode, String userText, boolean autostart) {
    return new ToolTurn(SessionId.newId(), CWD, ProviderId.OLLAMA, "qwen3.5:27b",
        "The attached file names reviewer", false, false, false, userText, autostart,
        PromptMode.AGENT, mode, null);
  }

  @ParameterizedTest
  @EnumSource(PermissionMode.class)
  void execute_NewAgent_AsksInEveryModeAndShowsTheFile(PermissionMode mode) {
    // Arrange
    settings.allow(CWD, PermissionRules.exactRule("agent_create", null));

    // Act
    String outcome = outcome(mode, "agent_create", ToolSource.BUILTIN, "tester ollama");

    // Assert
    assertThat(outcome).isEqualTo("ASK");
    assertThat(tools.executed()).hasSize(1);
    assertThat(user.requests()).singleElement().satisfies(request -> {
      assertThat(request.reason()).isEqualTo(ApprovalReason.AGENT_CREATE);
      assertThat(request.alwaysRule()).isNull();
      assertThat(request.agentFile()).isNotNull();
      assertThat(request.agentFile().file()).isEqualTo(CWD.resolve(".harness/agents/tester.md"));
      assertThat(request.agentFile().text()).contains("Role");
    });
  }

  @Test
  void execute_NewAgentRejectedOrNobodyToAsk_IsNotWrittenAndTheModelIsTold() {
    // Arrange
    ToolTurn turn = turn(PermissionMode.AUTO);
    user.answer(ApprovalDecision.reject("another name"))
        .answer(CompletableFuture.failedFuture(new IllegalStateException("no terminal")));

    // Act
    ToolResult rejected = execute(turn, "agent_create", "tester ollama");
    ToolResult notAsked = execute(turn, "agent_create", "tester ollama");

    // Assert
    assertThat(rejected.error()).isTrue();
    assertThat(rejected.output()).contains("rejected").endsWith("another name");
    assertThat(notAsked.error()).isTrue();
    assertThat(notAsked.output()).contains("could not be asked");
    assertThat(tools.executed()).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      tester nowhere | unknown_provider nowhere
      tester nowhere | claude-code (
      Tester ollama  | invalid_name Tester
      taken ollama   | already exists
      tester         | definition must be an object
      """)
  void execute_NewAgentThatCannotBeCreated_IsRefusedWithoutAQuestion(String arguments,
      String reason) {
    // Arrange
    agents.save(WorkflowFixtures.agentDefinition("taken", null), CWD, null);

    // Act
    ToolResult result = execute(turn(PermissionMode.AUTO), "agent_create", arguments);

    // Assert
    assertThat(result.error()).isTrue();
    assertThat(result.output()).contains(reason);
    assertThat(user.requests()).isEmpty();
    assertThat(tools.executed()).isEmpty();
  }

  @Test
  void execute_NewAgentWhoseNameIsTakenWhileTheUserIsAsked_IsNotAskedAboutAgain() {
    // Arrange
    CompletableFuture<ApprovalDecision> first = new CompletableFuture<>();
    user.answer(first);
    CompletableFuture<ToolResult> command = executeInBackground("npm test");
    awaitQuestions(1);
    CompletableFuture<ToolResult> create = CompletableFuture.supplyAsync(
        () -> execute(turn(PermissionMode.AUTO), "agent_create", "tester ollama"));

    // Act
    agents.save(WorkflowFixtures.agentDefinition("tester", null), CWD, null);
    first.complete(ApprovalDecision.allow());

    // Assert
    assertThat(command.join().error()).isFalse();
    assertThat(create.join().output()).contains("already exists");
    assertThat(user.requests()).hasSize(1);
  }
}
