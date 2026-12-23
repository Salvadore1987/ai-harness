package dev.localllm.harness.application.service;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.CancelWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.DecideWorkflowNodeCommand;
import dev.localllm.harness.application.dto.command.DeleteWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.ExecuteWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.ResumeWorkflowRunCommand;
import dev.localllm.harness.application.dto.command.StartWorkflowRunCommand;
import dev.localllm.harness.application.dto.query.GetWorkflowRunCriteria;
import dev.localllm.harness.application.dto.query.ListWorkflowRunsCriteria;
import dev.localllm.harness.application.dto.result.StartedWorkflowRunResult;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;
import dev.localllm.harness.application.exception.WorkflowNodeFailedException.Reason;
import dev.localllm.harness.application.exception.WorkflowNotFoundException;
import dev.localllm.harness.application.exception.WorkflowNotRunnableException;
import dev.localllm.harness.application.exception.WorkflowRunBusyException;
import dev.localllm.harness.application.exception.WorkflowRunNotFoundException;
import dev.localllm.harness.application.exception.WorkflowRunStateException;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeModelCatalogPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeToolCallInspectorPort;
import dev.localllm.harness.application.fixture.FakeToolExecutorPort;
import dev.localllm.harness.application.fixture.FixedContextBudgetPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowRunPort;
import dev.localllm.harness.application.fixture.RecordingWorkflowOutputPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.NodeFailure;
import dev.localllm.harness.application.model.NodeState;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowProblem.Kind;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.out.ChatModelPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs whole workflows on fakes: plan, decision of the user, code and a review that returns the
 * code once.
 */
class WorkflowRunnerTest {

  private static final Path CWD = Path.of("/work/project");
  private static final WorkflowNode PLAN =
      agent("Plan {{input}} {{approve}}", Map.of("done", "approve"));
  private static final WorkflowNode APPROVE = new WorkflowNode(WorkflowNodeType.DECISION, null,
      null, false, List.of(), "Approve {{plan}}?",
      Map.of("approved", List.of("code"), "rework", List.of("plan")), null, null, null);
  private static final WorkflowNode CODE =
      agent("Code {{plan}} {{review}}", Map.of("done", "review"));
  private static final WorkflowNode REVIEW =
      agent("Review {{code}}", Map.of("approved", "end", "changes", "code"));

  private final InMemoryWorkflowCatalogPort files = new InMemoryWorkflowCatalogPort();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final InMemoryWorkflowRunPort runs = new InMemoryWorkflowRunPort();
  private final InMemoryKnowledgeCatalogPort knowledge = new InMemoryKnowledgeCatalogPort();
  private final FakeToolExecutorPort tools =
      new FakeToolExecutorPort("read_file", "knowledge_search");
  private final FakeAgentEnginePort engine = new FakeAgentEnginePort();
  private final ScriptedModel model = new ScriptedModel();
  private final FakeModelCatalogPort models =
      new FakeModelCatalogPort(FakeModelCatalogPort.QWEN, FakeModelCatalogPort.CODELLAMA)
          .withModels(new ProviderId("claude-code"), FakeModelCatalogPort.CLAUDE);
  private RecordingWorkflowOutputPort output = new RecordingWorkflowOutputPort();
  private Process process = new Process();

  @BeforeEach
  void setUp() {
    define("feature", workflow("plan", PLAN, "approve", APPROVE, "code", CODE, "review", REVIEW));
  }

  @Test
  void run_PlanDecisionCodeReviewAndReturn_ReachesTheEnd() {
    // Arrange
    WorkflowRunId id = start("feature");

    // Act
    WorkflowRunSummaryResult waiting = execute(id);
    process.decide.execute(new DecideWorkflowNodeCommand(id, "approve", "rework", "shorter"));
    execute(id);
    WorkflowRun again = runs.find(id).orElseThrow();
    process.decide.execute(new DecideWorkflowNodeCommand(id, "approve", "approved", ""));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(waiting.status()).isEqualTo(WorkflowRunStatus.WAITING);
    assertThat(waiting.finishedAt()).isNull();
    assertThat(again.node("approve").question()).isEqualTo("Approve short plan?");
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(done.result()).isEqualTo("fine");
    assertThat(done.finishedAt()).isNotNull();
    WorkflowRun run = runs.find(id).orElseThrow();
    assertThat(run.active()).isEmpty();
    assertThat(run.nodes().keySet()).containsExactly("plan", "approve", "code", "review");
    assertThat(run.nodes().values()).extracting(NodeState::visits).containsExactly(2, 2, 2, 2);
    assertThat(run.node("code").answer()).isEqualTo("code v2");
    assertThat(run.node("review").outcome()).isEqualTo("approved");
    assertThat(run.node("code").usage()).isEqualTo(new TokenUsage(1, 2));
  }

  @Test
  void run_ProcessLostAtAnySave_GoesOnToTheSameEnd() {
    int lost = 0;
    boolean failed = true;
    while (failed) {
      // Arrange
      runs.failAfter(lost);

      // Act
      WorkflowRun run = driveToTheEnd();

      // Assert
      assertThat(run.result()).as("lost save %s", lost).isEqualTo("fine");
      assertThat(run.node("code").answer()).isEqualTo("code v2");
      failed = !runs.failurePending();
      lost++;
    }
    assertThat(lost).isGreaterThan(10);
  }

  @Test
  void run_EveryChange_IsShownAfterItWasStored() {
    // Arrange
    define("one", workflow("a", agent("Review code v2", Map.of("approved", "end"))));
    model.thinking = "hm";

    // Act
    WorkflowRunId id = start("one");
    execute(id);

    // Assert
    assertThat(output.changes())
        .containsExactly("RUNNING", "RUNNING a RUNNING", "COMPLETED a COMPLETED");
    assertThat(output.events()).extracting(NodeEvent::text).containsExactly("hm", "fi", "ne");
    assertThat(process.get.execute(new GetWorkflowRunCriteria(id)).events()).containsExactly(
        new NodeEvent("a", 1, NodeEvent.Kind.THINKING, "hm", null, null, null),
        new NodeEvent("a", 1, NodeEvent.Kind.CONTENT, "fine", null, null, null));
  }

  @Test
  void run_LoopOverTheLimit_StopsAndGetsItsVisitsBackOnResume() {
    // Arrange
    define("loop", workflow("code", agent("Code", Map.of("done", "review")),
        "review", agent("Review code v1", Map.of("approved", "end", "changes", "code"))));
    WorkflowRunId id = start("loop");

    // Act
    execute(id);
    WorkflowRun stopped = runs.find(id).orElseThrow();
    process.resume.execute(new ResumeWorkflowRunCommand(id, false));
    execute(id);

    // Assert
    assertThat(stopped.status()).isEqualTo(WorkflowRunStatus.FAILED);
    assertThat(stopped.active()).containsExactly("code");
    assertThat(stopped.node("code").visits()).isEqualTo(3);
    assertThat(stopped.node("code").failure()).extracting(NodeFailure::reason)
        .isEqualTo(Reason.VISIT_LIMIT);
    assertThat(runs.find(id).orElseThrow().nodes().values()).extracting(NodeState::visits)
        .containsExactly(6, 6);
    assertThat(process.get.execute(new GetWorkflowRunCriteria(id)).events())
        .filteredOn(event -> event.kind() == NodeEvent.Kind.FAILURE)
        .extracting(NodeEvent::node, NodeEvent::visit)
        .containsExactly(tuple("code", 3), tuple("code", 6));
  }

  @Test
  void run_LoopOverTheLimitWithOnLimit_AsksTheDecisionWithTheLoop() {
    // Arrange
    WorkflowNode code = new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen3.5:27b", false,
        List.of(), "Code", Map.of("done", List.of("review")), null, null, "ask");
    WorkflowNode ask = new WorkflowNode(WorkflowNodeType.DECISION, null, null, false, List.of(),
        "Keep going?", Map.of("again", List.of("code"), "stop", List.of("end")), null, null,
        null);
    define("loop", workflow("code", code,
        "review", agent("Review code v1", Map.of("approved", "end", "changes", "code")),
        "ask", ask));
    WorkflowRunId id = start("loop");

    // Act
    WorkflowRunSummaryResult waiting = execute(id);
    WorkflowRun asked = runs.find(id).orElseThrow();
    process.decide.execute(new DecideWorkflowNodeCommand(id, "ask", "again", ""));
    WorkflowRunSummaryResult again = execute(id);
    process.decide.execute(new DecideWorkflowNodeCommand(id, "ask", "stop", ""));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(waiting.status()).isEqualTo(WorkflowRunStatus.WAITING);
    assertThat(asked.waiting()).containsExactly("ask");
    assertThat(asked.node("code").failure()).isNull();
    assertThat(asked.node("ask").question()).startsWith("Keep going?\n\n")
        .contains("Узел code выполнялся 3 раза и исчерпал лимит maxVisits (3).",
            "Последним его вернул review с исходом changes:");
    assertThat(again.status()).isEqualTo(WorkflowRunStatus.WAITING);
    assertThat(runs.find(id).orElseThrow().node("code").visits()).isEqualTo(6);
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
  }

  @Test
  void run_FailedNode_IsTheOnlyOneRepeatedOnResume() {
    // Arrange
    define("two", workflow("plan", agent("Plan", Map.of("done", "code")),
        "code", agent("Code", Map.of("done", "end"))));
    model.failure = "Code";
    WorkflowRunId id = start("two");

    // Act
    execute(id);
    WorkflowRun failed = runs.find(id).orElseThrow();
    model.failure = "none";
    process.resume.execute(new ResumeWorkflowRunCommand(id, false));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(failed.status()).isEqualTo(WorkflowRunStatus.FAILED);
    assertThat(failed.node("code").failure())
        .isEqualTo(new NodeFailure(Reason.ERROR, "model is down"));
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(runs.find(id).orElseThrow().nodes().values()).extracting(NodeState::visits)
        .containsExactly(1, 2);
  }

  @Test
  void resume_WithReload_TakesTheFixedPromptAndKeepsTheDoneNodes() {
    // Arrange
    define("test", workflow("plan", agent("Plan", Map.of("done", "code")),
        "code", agent("Code broken", Map.of("done", "end"))));
    model.failure = "Code broken";
    WorkflowRunId id = start("test");
    execute(id);
    String revision = files.find(new WorkflowName("test"), null).orElseThrow().revision();
    String fixed = files.save(new WorkflowName("test"), workflow(
        "plan", agent("Plan", Map.of("done", "code")),
        "code", agent("Code", Map.of("done", "end"))), null, revision);

    // Act
    process.resume.execute(new ResumeWorkflowRunCommand(id, true));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    WorkflowRun run = runs.find(id).orElseThrow();
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(run.definitionOf("code").prompt()).isEqualTo("Code");
    assertThat(run.scope()).isEqualTo(WorkflowScope.GLOBAL);
    assertThat(run.revision()).isEqualTo(fixed);
    assertThat(run.nodes().values()).extracting(NodeState::visits).containsExactly(1, 2);
  }

  @Test
  void resume_WithReloadOfAGraphWithoutAnEnteredNode_IsRefusedAndKeepsTheCopy() {
    // Arrange
    define("test", workflow("plan", agent("Plan", Map.of("done", "code")),
        "code", agent("Code broken", Map.of("done", "end"))));
    model.failure = "Code broken";
    WorkflowRunId id = start("test");
    execute(id);
    String revision = files.find(new WorkflowName("test"), null).orElseThrow().revision();
    files.save(new WorkflowName("test"), workflow(
        "code", agent("Code", Map.of("done", "end"))), null, revision);

    // Act & Assert
    assertThatThrownBy(() -> process.resume.execute(new ResumeWorkflowRunCommand(id, true)))
        .isInstanceOf(WorkflowRunStateException.class).hasMessageContaining("plan");
    assertThat(runs.find(id).orElseThrow().definitionOf("code").prompt()).isEqualTo("Code broken");
    model.failure = "none";
    process.resume.execute(new ResumeWorkflowRunCommand(id, false));
    assertThat(execute(id).status()).isEqualTo(WorkflowRunStatus.COMPLETED);
  }

  @Test
  void run_ChangedFile_DoesNotChangeTheStartedRun() {
    // Arrange
    WorkflowRunId id = start("feature");
    execute(id);
    files.delete(new WorkflowName("feature"), null);

    // Act
    process.decide.execute(new DecideWorkflowNodeCommand(id, "approve", "approved", ""));

    // Assert
    assertThat(execute(id).status()).isEqualTo(WorkflowRunStatus.COMPLETED);
  }

  @Test
  void run_AgentChangedOrDeletedAfterTheStart_WorksByTheCopyUntilReload() {
    // Arrange
    String revision = agents.save(agent("coder", "First role"), null, null);
    define("test", workflow("code", new WorkflowNode(WorkflowNodeType.AGENT, "coder", null,
        null, false, List.of(), "Code {{input}}", Map.of("done", List.of("end")), null, null,
        null)));
    WorkflowRunId id = start("test");
    agents.save(agent("coder", "Second role"), null, revision);
    model.failure = "Code";

    // Act
    execute(id);
    agents.delete(new AgentName("coder"), null);
    process.resume.execute(new ResumeWorkflowRunCommand(id, false));
    execute(id);
    assertThatThrownBy(() -> process.resume.execute(new ResumeWorkflowRunCommand(id, true)))
        .isInstanceOfSatisfying(WorkflowNotRunnableException.class, error ->
            assertThat(error.getProblems())
                .containsExactly(new WorkflowProblem(Kind.UNKNOWN_AGENT, "code", "coder")));
    String latest = agents.save(agent("coder", "Third role"), null, null);
    model.failure = "none";
    process.resume.execute(new ResumeWorkflowRunCommand(id, true));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    // The fake calls a tool first, so the node that succeeds makes two requests.
    assertThat(model.systemPrompts).hasSize(4);
    assertThat(model.systemPrompts.get(0)).contains("First role");
    assertThat(model.systemPrompts.get(1)).contains("First role");
    assertThat(model.systemPrompts.subList(2, 4))
        .allSatisfy(prompt -> assertThat(prompt).contains("Third role"));
    assertThat(runs.find(id).orElseThrow().agents().get("coder").revision()).isEqualTo(latest);
  }

  @Test
  void start_AgentWithAModelThatCannotWork_NamesTheProblemsOfItsNode() {
    // Arrange
    agents.save(new AgentDefinition("weak", "d", "ollama", "codellama:7b-instruct", true,
        List.of(), "", null, null, Map.of()), null, null);

    // Act & Assert
    assertProblems(workflow("a",
        WorkflowFixtures.agentNode("weak", Map.of("done", List.of("end")))),
        new WorkflowProblem(Kind.MODEL_WITHOUT_TOOLS, "a", "codellama:7b-instruct"),
        new WorkflowProblem(Kind.MODEL_WITHOUT_THINKING, "a", "codellama:7b-instruct"));
  }

  @Test
  void cancel_RunningEngine_InterruptsItAndTheRunCanGoOn() {
    // Arrange
    define("engine", workflow("a", new WorkflowNode(WorkflowNodeType.AGENT, "claude-code",
        "claude-opus-5-5", false, List.of(), "Work", Map.of("done", List.of("end")), null,
        null, null)));
    WorkflowRunId id = start("engine");
    engine.status(TurnStatus.CANCELLED).cancelBeforeCalls(
        () -> assertThat(process.cancel.execute(new CancelWorkflowRunCommand(id))).isTrue());

    // Act
    WorkflowRunSummaryResult cancelled = execute(id);
    engine.status(TurnStatus.COMPLETED).cancelBeforeCalls(() -> { }).answer("ok", null);
    process.resume.execute(new ResumeWorkflowRunCommand(id, false));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(cancelled.status()).isEqualTo(WorkflowRunStatus.CANCELLED);
    assertThat(engine.cancelled()).containsExactly(engine.closed().getFirst());
    assertThat(model.cancels).isEqualTo(1);
    assertThat(done.result()).isEqualTo("ok");
  }

  @Test
  void cancel_BeforeTheExecution_StartsNoNode() {
    // Arrange
    WorkflowRunId id = start("feature");

    // Act
    process.cancel.execute(new CancelWorkflowRunCommand(id));

    // Assert
    assertThat(execute(id).status()).isEqualTo(WorkflowRunStatus.CANCELLED);
    assertThat(runs.find(id).orElseThrow().nodes()).isEmpty();
  }

  @Test
  void cancel_WaitingRun_AsksAgainAfterResume() {
    // Arrange
    WorkflowRunId id = start("feature");
    execute(id);

    // Act
    boolean cancelled = process.cancel.execute(new CancelWorkflowRunCommand(id));
    WorkflowRunStatus stopped = runs.find(id).orElseThrow().status();
    process.resume.execute(new ResumeWorkflowRunCommand(id, false));

    // Assert
    assertThat(cancelled).isTrue();
    assertThat(stopped).isEqualTo(WorkflowRunStatus.CANCELLED);
    assertThat(process.cancel.execute(new CancelWorkflowRunCommand(WorkflowRunId.newId())))
        .isFalse();
    assertThat(execute(id).status()).isEqualTo(WorkflowRunStatus.WAITING);
    assertThat(runs.find(id).orElseThrow().node("approve").status())
        .isEqualTo(NodeStatus.WAITING);
  }

  @Test
  void run_Fork_RunsTheBranchesAtOnceAndJoinsThem() {
    // Arrange: each branch waits in the model until the other one has come too
    define("fork", forked(agent("Bugs {{code}}", Map.of("done", "reviews"))));
    model.meeting = new CyclicBarrier(2);

    // Act
    WorkflowRunSummaryResult done = execute(start("fork"));

    // Assert
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(done.result()).isEqualTo("Sum no bugs | tidy");
    WorkflowRun run = runs.find(done.runId()).orElseThrow();
    assertThat(run.nodes().values()).extracting(NodeState::visits).containsOnly(1);
    assertThat(run.node("reviews").status()).isEqualTo(NodeStatus.COMPLETED);
    assertThat(output.changes()).containsSubsequence("RUNNING bugs RUNNING",
        "RUNNING style RUNNING", "RUNNING reviews COMPLETED", "COMPLETED sum COMPLETED");
  }

  @Test
  void run_ExampleOfTheSpec_ForksInTheReviewLoopAndEnds() {
    // Arrange: plan, decision, code, two parallel reviews joined, a summary that returns once
    define("spec", workflow("plan", PLAN, "approve", APPROVE,
        "code", new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen3.5:27b", false,
            List.of(), "Code {{plan}} {{review}}", Map.of("done", List.of("bugs", "style")), null,
            null, null),
        "bugs", agent("Bugs {{plan}}", Map.of("done", "reviews")),
        "style", agent("Style {{code}}", Map.of("done", "reviews")),
        "reviews", WorkflowFixtures.joinTo("review"),
        "review", agent("Review {{bugs}} {{style}} {{code}}",
            Map.of("approved", "end", "changes", "code"))));
    WorkflowRunId id = start("spec");

    // Act
    execute(id);
    process.decide.execute(new DecideWorkflowNodeCommand(id, "approve", "approved", ""));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(done.result()).isEqualTo("fine");
    assertThat(runs.find(id).orElseThrow().nodes()).extractingFromEntries(
        entry -> entry.getKey() + " " + entry.getValue().visits())
        .containsExactlyInAnyOrder("plan 1", "approve 1", "code 2", "bugs 2", "style 2",
            "reviews 2", "review 2");
  }

  @Test
  void run_FailedBranch_LetsTheOtherEndAndIsTheOnlyOneResumed() {
    // Arrange
    define("fork", forked(agent("Bugs {{code}}", Map.of("done", "reviews"))));
    model.failure = "Bugs";
    WorkflowRunId id = start("fork");

    // Act
    WorkflowRunSummaryResult failed = execute(id);
    WorkflowRun stopped = runs.find(id).orElseThrow();
    model.failure = "none";
    process.resume.execute(new ResumeWorkflowRunCommand(id, false));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(failed.status()).isEqualTo(WorkflowRunStatus.FAILED);
    assertThat(stopped.active()).containsExactly("bugs");
    assertThat(stopped.node("bugs").status()).isEqualTo(NodeStatus.FAILED);
    assertThat(stopped.node("style").answer()).isEqualTo("tidy");
    assertThat(stopped.nodes()).doesNotContainKey("reviews");
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(runs.find(id).orElseThrow().nodes()).extractingFromEntries(
        entry -> entry.getKey() + " " + entry.getValue().visits())
        .containsExactly("code 1", "bugs 2", "style 1", "reviews 1", "sum 1");
  }

  @RepeatedTest(20)
  void cancel_TwoRunningBranches_StopsBothAndTheRunCanGoOn() throws InterruptedException {
    // Arrange: both branches wait in the model until they are cancelled
    define("fork", forked(agent("Bugs {{code}}", Map.of("done", "reviews"))));
    model.hold = true;
    WorkflowRunId id = start("fork");
    Thread user = Thread.ofVirtual().start(() -> {
      await(model.started);
      process.cancel.execute(new CancelWorkflowRunCommand(id));
    });

    // Act
    WorkflowRunSummaryResult cancelled = execute(id);
    user.join();
    WorkflowRun stopped = runs.find(id).orElseThrow();
    model.hold = false;
    process.resume.execute(new ResumeWorkflowRunCommand(id, false));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(cancelled.status()).isEqualTo(WorkflowRunStatus.CANCELLED);
    assertThat(stopped.active()).containsExactlyInAnyOrder("bugs", "style");
    assertThat(List.of(stopped.node("bugs").status(), stopped.node("style").status()))
        .containsOnly(NodeStatus.CANCELLED);
    assertThat(model.cancels).isEqualTo(1);
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
  }

  @RepeatedTest(20)
  void cancel_BeforeTheBranchesStart_StartsNone() {
    // Arrange: the user cancels while the node before the fork works
    define("fork", forked(agent("Bugs {{code}}", Map.of("done", "reviews"))));
    WorkflowRunId id = start("fork");
    model.onCode = () -> process.cancel.execute(new CancelWorkflowRunCommand(id));

    // Act
    WorkflowRunSummaryResult cancelled = execute(id);

    // Assert
    assertThat(cancelled.status()).isEqualTo(WorkflowRunStatus.CANCELLED);
    assertThat(model.requests).noneMatch(prompt -> prompt.startsWith("Bugs")
        || prompt.startsWith("Style"));
  }

  @Test
  void run_DecisionInABranch_WaitsAfterTheOtherBranchEnded() {
    // Arrange
    define("fork", forked(new WorkflowNode(WorkflowNodeType.DECISION, null, null, false,
        List.of(), "Ok {{code}}?", Map.of("yes", List.of("reviews")), null, null, null)));
    WorkflowRunId id = start("fork");

    // Act
    WorkflowRunSummaryResult waiting = execute(id);
    WorkflowRun asked = runs.find(id).orElseThrow();
    process.decide.execute(new DecideWorkflowNodeCommand(id, "bugs", "yes", "looks good"));
    WorkflowRunSummaryResult done = execute(id);

    // Assert
    assertThat(waiting.status()).isEqualTo(WorkflowRunStatus.WAITING);
    assertThat(asked.waiting()).containsExactly("bugs");
    assertThat(asked.node("style").status()).isEqualTo(NodeStatus.COMPLETED);
    assertThat(done.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(done.result()).isEqualTo("Sum looks good | tidy");
  }

  @Test
  void start_WhileAnotherRunIsPrepared_IsRefused() {
    // Arrange
    WorkflowRunId first = start("feature");

    // Act & Assert
    assertThatThrownBy(() -> start("feature")).isInstanceOf(WorkflowRunBusyException.class);
    assertThatThrownBy(() -> process.delete.execute(new DeleteWorkflowRunCommand(first)))
        .isInstanceOf(WorkflowRunBusyException.class);
    execute(first);
    assertThatThrownBy(() -> execute(first)).isInstanceOf(WorkflowRunStateException.class);
    assertThat(execute(start("feature")).status()).isEqualTo(WorkflowRunStatus.WAITING);
  }

  @Test
  void decideAndResume_InTheWrongState_AreRefusedAndFreeTheSlot() {
    // Arrange
    WorkflowRunId id = start("feature");
    execute(id);

    // Act & Assert
    assertThatThrownBy(() -> process.resume.execute(new ResumeWorkflowRunCommand(id, false)))
        .isInstanceOf(WorkflowRunStateException.class);
    assertThatThrownBy(() -> process.decide.execute(
        new DecideWorkflowNodeCommand(id, "plan", "done", "")))
        .isInstanceOf(WorkflowRunStateException.class);
    assertThatThrownBy(() -> process.decide.execute(
        new DecideWorkflowNodeCommand(id, "approve", "maybe", "")))
        .isInstanceOf(WorkflowRunStateException.class);
    assertThatThrownBy(() -> process.resume.execute(
        new ResumeWorkflowRunCommand(WorkflowRunId.newId(), false)))
        .isInstanceOf(WorkflowRunNotFoundException.class);
    process.decide.execute(new DecideWorkflowNodeCommand(id, "approve", "approved", ""));
    assertThat(execute(id).status()).isEqualTo(WorkflowRunStatus.COMPLETED);
  }

  @Test
  void listAndDelete_Runs_OfTheDirectory() {
    // Arrange
    WorkflowRunId older = start("feature");
    execute(older);
    WorkflowRunId newer = start("feature");
    execute(newer);

    // Act & Assert: ids of one millisecond are ordered by their random part
    assertThat(process.list.execute(new ListWorkflowRunsCriteria(CWD)))
        .extracting(WorkflowRunSummaryResult::runId)
        .containsExactlyElementsOf(newer.toString().compareTo(older.toString()) > 0
            ? List.of(newer, older) : List.of(older, newer));
    assertThat(process.list.execute(new ListWorkflowRunsCriteria(Path.of("/other")))).isEmpty();
    assertThat(process.delete.execute(new DeleteWorkflowRunCommand(older))).isTrue();
    assertThatThrownBy(() -> process.get.execute(new GetWorkflowRunCriteria(older)))
        .isInstanceOf(WorkflowRunNotFoundException.class);
  }

  @Test
  void start_ProjectWorkflow_HidesTheGlobalOne() {
    // Arrange
    files.save(new WorkflowName("feature"),
        workflow("a", agent("Plan", Map.of("done", "end"))), CWD, null);

    // Act & Assert
    assertThat(execute(start("feature")).status()).isEqualTo(WorkflowRunStatus.COMPLETED);
  }

  @Test
  void start_MissingOrBrokenFile_IsRefused() {
    // Arrange
    files.addBroken("broken", "line 3");

    // Act & Assert
    assertThatThrownBy(() -> start("absent")).isInstanceOf(WorkflowNotFoundException.class);
    assertThatThrownBy(() -> start("broken")).isInstanceOf(WorkflowNotRunnableException.class)
        .hasMessageContaining("line 3");
  }

  @Test
  void start_EnvironmentNotReady_NamesEveryProblemAndAsksNoModel() {
    // Act & Assert
    assertProblems(workflow(
        "a", node("nowhere", "m", false, "b"),
        "b", node("anthropic", "m", false, "c"),
        "c", node("ollama", "absent", false, "d", "gone"),
        "d", node("ollama", "codellama:7b-instruct", true, "end", "read_file")),
        new WorkflowProblem(Kind.PROVIDER_NOT_FOUND, "a", "nowhere"),
        new WorkflowProblem(Kind.PROVIDER_UNAVAILABLE, "b", "anthropic"),
        new WorkflowProblem(Kind.TOOL_NOT_FOUND, "c", "gone"),
        new WorkflowProblem(Kind.MODEL_NOT_FOUND, "c", "absent"),
        new WorkflowProblem(Kind.MODEL_WITHOUT_TOOLS, "d", "codellama:7b-instruct"),
        new WorkflowProblem(Kind.MODEL_WITHOUT_THINKING, "d", "codellama:7b-instruct"));
    assertThat(model.requests).isEmpty();
  }

  @Test
  void start_SearchWithoutCollections_OnlyWarns() {
    // Arrange
    define("search", workflow("a", node("ollama", "qwen3.5:27b", false, "end",
        "knowledge_search")));
    StartWorkflowRunCommand command = new StartWorkflowRunCommand("search", CWD, "task");

    // Act
    StartedWorkflowRunResult first = process.start.execute(command);
    execute(first.runId());
    knowledge.global("docs", true);

    // Assert
    assertThat(first.warnings()).containsExactly(new WorkflowProblem(Kind.NO_KNOWLEDGE, "a", null));
    assertThat(process.start.execute(command).warnings()).isEmpty();
  }

  private void assertProblems(WorkflowDefinition definition, WorkflowProblem... expected) {
    define("bad", definition);
    assertThatThrownBy(() -> start("bad"))
        .isInstanceOfSatisfying(WorkflowNotRunnableException.class,
            error -> assertThat(error.getProblems()).containsExactly(expected));
    assertThat(runs.list()).isEmpty();
  }

  /** Does what a user would: starts, decides and resumes; a failed save loses the process. */
  private WorkflowRun driveToTheEnd() {
    runs.list().forEach(run -> runs.delete(run.id()));
    for (int step = 0; step < 20; step++) {
      try {
        WorkflowRun run = runs.list().stream().findFirst().orElse(null);
        if (run == null) {
          execute(start("feature"));
        } else if (run.status() == WorkflowRunStatus.COMPLETED) {
          return run;
        } else if (run.status() == WorkflowRunStatus.WAITING) {
          process.decide.execute(new DecideWorkflowNodeCommand(
              run.id(), "approve", "approved", ""));
          execute(run.id());
        } else {
          assertThat(run.status()).isEqualTo(WorkflowRunStatus.INTERRUPTED);
          process.resume.execute(new ResumeWorkflowRunCommand(run.id(), false));
          execute(run.id());
        }
      } catch (UncheckedIOException e) {
        process = new Process();
      }
    }
    throw new AssertionError("The run does not end");
  }

  private static AgentDefinition agent(String name, String role) {
    return new AgentDefinition(name, "d", "ollama", "qwen3.5:27b", false, List.of(), role, null,
        null, Map.of());
  }

  private void define(String name, WorkflowDefinition definition) {
    files.save(new WorkflowName(name), definition, null, null);
  }

  private WorkflowRunId start(String name) {
    return process.start.execute(new StartWorkflowRunCommand(name, CWD, "task")).runId();
  }

  private WorkflowRunSummaryResult execute(WorkflowRunId id) {
    return process.execute.execute(new ExecuteWorkflowRunCommand(id));
  }

  private static WorkflowDefinition workflow(Object... idsAndNodes) {
    Map<String, WorkflowNode> nodes = new LinkedHashMap<>();
    for (int i = 0; i < idsAndNodes.length; i += 2) {
      nodes.put((String) idsAndNodes[i], (WorkflowNode) idsAndNodes[i + 1]);
    }
    return new WorkflowDefinition("test", null, (String) idsAndNodes[0], nodes);
  }

  private static WorkflowNode agent(String prompt, Map<String, String> outcomes) {
    Map<String, List<String>> targets = new LinkedHashMap<>();
    outcomes.forEach((outcome, target) -> targets.put(outcome, List.of(target)));
    return new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen3.5:27b", false, List.of(),
        prompt, targets, null, null, null);
  }

  /** Code, then {@code bugs} next to a review of the style, joined for a summary. */
  private static WorkflowDefinition forked(WorkflowNode bugs) {
    return workflow("code", new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen3.5:27b",
            false, List.of(), "Code {{input}}", Map.of("done", List.of("bugs", "style")), null,
            null, null),
        "bugs", bugs, "style", agent("Style {{code}}", Map.of("done", "reviews")),
        "reviews", WorkflowFixtures.joinTo("sum"),
        "sum", agent("Sum {{bugs}} | {{style}}", Map.of("done", "end")));
  }

  private static void await(CountDownLatch latch) {
    try {
      assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  private static WorkflowNode node(String provider, String model, boolean thinking,
      String target, String... tools) {
    return new WorkflowNode(WorkflowNodeType.AGENT, provider, model, thinking, List.of(tools),
        "Plan", Map.of("done", List.of(target)), null, null, null);
  }

  /** The services of one harness process over the shared files. */
  private final class Process {

    private final WorkflowApplicationMapper mapper =
        Mappers.getMapper(WorkflowApplicationMapper.class);
    private final AgentApplicationMapper agentMapper =
        Mappers.getMapper(AgentApplicationMapper.class);
    private final FakeProviderCatalogPort providers = new FakeProviderCatalogPort(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE,
        FakeProviderCatalogPort.ANTHROPIC_UNAVAILABLE);
    private final WorkflowRunSlot slot =
        new WorkflowRunSlot(runs, model, engine, new TurnCancellation());
    private final WorkflowCatalog catalog = new WorkflowCatalog(new FakeProjectDirectoryPort());
    private final WorkflowPreflight preflight = new WorkflowPreflight(
        WorkflowFixtures.validator(agents), providers, models, tools, knowledge.catalog(),
        agentMapper);
    private final StartWorkflowRunService start =
        new StartWorkflowRunService(catalog, files, preflight, slot, Clock.systemUTC());
    private final ResumeWorkflowRunService resume =
        new ResumeWorkflowRunService(catalog, files, preflight, slot);
    private final DecideWorkflowNodeService decide =
        new DecideWorkflowNodeService(slot, Clock.systemUTC());
    private final CancelWorkflowRunService cancel =
        new CancelWorkflowRunService(slot, runs, Clock.systemUTC());
    private final DeleteWorkflowRunService delete = new DeleteWorkflowRunService(runs);
    private final GetWorkflowRunQueryService get = new GetWorkflowRunQueryService(runs);
    private final ListWorkflowRunsQueryService list =
        new ListWorkflowRunsQueryService(runs, mapper);
    private final ExecuteWorkflowRunService execute = new ExecuteWorkflowRunService(
        new WorkflowRunner(slot, nodeExecutor(), runs, output, Clock.systemUTC()), mapper);

    private NodeExecutor nodeExecutor() {
      return new NodeExecutor(new AgentTurns(
          new FakeToolCallInspectorPort(), new InMemoryPermissionSettingsPort(),
          model,
          engine,
          providers,
          new ContextMeter(new FixedContextBudgetPort(65_536), new ContextPolicy(0.8, 0.25, 4.0)),
          new SystemPromptBuilder(new FakeInstructionsPort(), new InMemoryMemoryPort().catalog(),
              new InMemorySkillCatalogPort().catalog(), knowledge.catalog(),
              criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)),
          new AgentPolicy(4, 2),
          Clock.systemUTC(),
          Mappers.getMapper(TurnApplicationMapper.class)),
          tools, new FakeToolCallInspectorPort(), mapper, agentMapper);
    }
  }

  /** Answers by the prompt alone, so a repeated visit gives the same result. */
  private static final class ScriptedModel implements ChatModelPort {

    private final List<String> requests = Collections.synchronizedList(new ArrayList<>());
    private final List<String> systemPrompts = Collections.synchronizedList(new ArrayList<>());
    private final CountDownLatch started = new CountDownLatch(2);
    private final CountDownLatch released = new CountDownLatch(1);
    private volatile String thinking = "";
    private volatile String failure = "none";
    private volatile int cancels;
    private volatile boolean hold;
    private volatile @Nullable CyclicBarrier meeting;
    private volatile Runnable onCode = () -> { };

    @Override
    public ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunks) {
      String prompt = request.messages().stream()
          .filter(message -> message.role() == Role.USER).findFirst().orElseThrow().content();
      requests.add(prompt);
      systemPrompts.add(request.messages().getFirst().content());
      if (prompt.startsWith(failure)) {
        throw new IllegalStateException("model is down");
      }
      String word = prompt.split(" ")[0].strip();
      if (held(word)) {
        return new ChatCompletion("", TurnStatus.CANCELLED, new TokenUsage(1, 0),
            Duration.ofMillis(1), List.of(), null, null);
      }
      boolean good = prompt.contains("code v2");
      boolean chooses = !request.tools().isEmpty()
          && request.messages().getLast().role() == Role.USER;
      if (chooses) {
        return completion("", List.of(
            new ToolCall("c1", "workflow_outcome", good ? "approved" : "changes")));
      }
      if (!thinking.isEmpty()) {
        chunks.accept(new ChatChunk.Thinking(thinking));
      }
      Map<String, Function<String, String>> answers = Map.of(
          "Plan", text -> text.contains("shorter") ? "short plan" : "long plan",
          "Code", text -> text.contains("fix it") ? "code v2" : "code v1",
          "Review", text -> good ? "fine" : "fix it",
          "Bugs", text -> "no bugs",
          "Style", text -> "tidy",
          "Sum", text -> text);
      String answer = answers.get(word).apply(prompt);
      chunks.accept(new ChatChunk.Content(answer.substring(0, 2)));
      chunks.accept(new ChatChunk.Content(answer.substring(2)));
      return completion(answer, List.of());
    }

    /** Lets the test act on the node before the fork; holds a branch until it is cancelled. */
    private boolean held(String word) {
      if (word.equals("Code")) {
        onCode.run();
      }
      if (!word.equals("Bugs") && !word.equals("Style") || !meet()) {
        return false;
      }
      started.countDown();
      await(released);
      return true;
    }

    /** Waits for the other branch if asked to; tells whether to hold until cancelled. */
    private boolean meet() {
      CyclicBarrier barrier = meeting;
      if (barrier != null) {
        try {
          barrier.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException | BrokenBarrierException | TimeoutException e) {
          throw new IllegalStateException("the branches did not run at once", e);
        }
      }
      return hold;
    }

    private static ChatCompletion completion(String text, List<ToolCall> calls) {
      return new ChatCompletion(text, TurnStatus.COMPLETED, new TokenUsage(1, 2),
          Duration.ofMillis(1), calls, null, null);
    }

    @Override
    public void cancelActive() {
      cancels++;
      released.countDown();
    }
  }
}
