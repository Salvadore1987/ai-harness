package dev.localllm.harness.application.service;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

import org.junit.jupiter.api.BeforeEach;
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
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemoryPermissionSettingsPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowRunPort;
import dev.localllm.harness.application.fixture.RecordingWorkflowOutputPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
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
import dev.localllm.harness.application.port.out.ChatModelPort;

import static org.assertj.core.api.Assertions.assertThat;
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
      Map.of("approved", List.of("code"), "rework", List.of("plan")), null, null);
  private static final WorkflowNode CODE =
      agent("Code {{plan}} {{review}}", Map.of("done", "review"));
  private static final WorkflowNode REVIEW =
      agent("Review {{code}}", Map.of("approved", "end", "changes", "code"));

  private final InMemoryWorkflowCatalogPort files = new InMemoryWorkflowCatalogPort();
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
        new NodeEvent("a", 1, NodeEvent.Kind.THINKING, "hm", null, null),
        new NodeEvent("a", 1, NodeEvent.Kind.CONTENT, "fine", null, null));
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
    process.resume.execute(new ResumeWorkflowRunCommand(id));
    execute(id);

    // Assert
    assertThat(stopped.status()).isEqualTo(WorkflowRunStatus.FAILED);
    assertThat(stopped.active()).containsExactly("code");
    assertThat(stopped.node("code").visits()).isEqualTo(3);
    assertThat(stopped.node("code").failure()).extracting(NodeFailure::reason)
        .isEqualTo(Reason.VISIT_LIMIT);
    assertThat(runs.find(id).orElseThrow().nodes().values()).extracting(NodeState::visits)
        .containsExactly(6, 6);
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
    process.resume.execute(new ResumeWorkflowRunCommand(id));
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
  void cancel_RunningEngine_InterruptsItAndTheRunCanGoOn() {
    // Arrange
    define("engine", workflow("a", new WorkflowNode(WorkflowNodeType.AGENT, "claude-code",
        "claude-opus-5-5", false, List.of(), "Work", Map.of("done", List.of("end")), null,
        null)));
    WorkflowRunId id = start("engine");
    engine.status(TurnStatus.CANCELLED).cancelBeforeCalls(
        () -> assertThat(process.cancel.execute(new CancelWorkflowRunCommand(id))).isTrue());

    // Act
    WorkflowRunSummaryResult cancelled = execute(id);
    engine.status(TurnStatus.COMPLETED).cancelBeforeCalls(() -> { }).answer("ok", null);
    process.resume.execute(new ResumeWorkflowRunCommand(id));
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
    process.resume.execute(new ResumeWorkflowRunCommand(id));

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
    assertThatThrownBy(() -> process.resume.execute(new ResumeWorkflowRunCommand(id)))
        .isInstanceOf(WorkflowRunStateException.class);
    assertThatThrownBy(() -> process.decide.execute(
        new DecideWorkflowNodeCommand(id, "plan", "done", "")))
        .isInstanceOf(WorkflowRunStateException.class);
    assertThatThrownBy(() -> process.decide.execute(
        new DecideWorkflowNodeCommand(id, "approve", "maybe", "")))
        .isInstanceOf(WorkflowRunStateException.class);
    assertThatThrownBy(() -> process.resume.execute(
        new ResumeWorkflowRunCommand(WorkflowRunId.newId())))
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

    // Act & Assert
    assertThat(process.list.execute(new ListWorkflowRunsCriteria(CWD)))
        .extracting(WorkflowRunSummaryResult::runId).containsExactly(newer, older);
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
  void start_Fork_IsRefusedWithAClearProblem() {
    // Arrange
    WorkflowNode join = new WorkflowNode(WorkflowNodeType.JOIN, null, null, false, List.of(),
        null, Map.of("done", List.of("end")), null, null);
    WorkflowNode fork = new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen3.5:27b", false,
        List.of(), "Plan", Map.of("done", List.of("a", "b")), null, null);
    WorkflowNode branch = agent("Plan", Map.of("done", "join"));

    // Act & Assert
    assertProblems(workflow("fork", fork, "a", branch, "b", branch, "join", join),
        new WorkflowProblem(Kind.FORK_NOT_SUPPORTED, "fork", "done"));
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
          process.resume.execute(new ResumeWorkflowRunCommand(run.id()));
          execute(run.id());
        }
      } catch (UncheckedIOException e) {
        process = new Process();
      }
    }
    throw new AssertionError("The run does not end");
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
        prompt, targets, null, null);
  }

  private static WorkflowNode node(String provider, String model, boolean thinking,
      String target, String... tools) {
    return new WorkflowNode(WorkflowNodeType.AGENT, provider, model, thinking, List.of(tools),
        "Plan", Map.of("done", List.of(target)), null, null);
  }

  /** The services of one harness process over the shared files. */
  private final class Process {

    private final WorkflowApplicationMapper mapper =
        Mappers.getMapper(WorkflowApplicationMapper.class);
    private final FakeProviderCatalogPort providers = new FakeProviderCatalogPort(
        FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.CLAUDE_CODE,
        FakeProviderCatalogPort.ANTHROPIC_UNAVAILABLE);
    private final WorkflowRunSlot slot =
        new WorkflowRunSlot(runs, model, engine, new TurnCancellation());
    private final StartWorkflowRunService start = new StartWorkflowRunService(
        new WorkflowCatalog(new FakeProjectDirectoryPort()), files,
        new WorkflowPreflight(new WorkflowValidator(), providers, models, tools,
            knowledge.catalog()), slot, Clock.systemUTC());
    private final ResumeWorkflowRunService resume = new ResumeWorkflowRunService(slot);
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
      return new NodeExecutor(tools, new FakeToolCallInspectorPort(),
          new InMemoryPermissionSettingsPort(), model, engine, providers,
          new ContextMeter(new FixedContextBudgetPort(65_536), new ContextPolicy(0.8, 0.25, 4.0)),
          new SystemPromptBuilder(new FakeInstructionsPort(), new InMemoryMemoryPort().catalog(),
              new InMemorySkillCatalogPort().catalog(), knowledge.catalog(),
              criteria -> List.of(), new PromptPolicy(8000, 4000, 4000, 4000)),
          new AgentPolicy(4, 2), Clock.systemUTC(), Mappers.getMapper(TurnApplicationMapper.class),
          mapper);
    }
  }

  /** Answers by the prompt alone, so a repeated visit gives the same result. */
  private static final class ScriptedModel implements ChatModelPort {

    private final List<String> requests = new ArrayList<>();
    private String thinking = "";
    private String failure = "none";
    private int cancels;

    @Override
    public ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunks) {
      String prompt = request.messages().stream()
          .filter(message -> message.role() == Role.USER).findFirst().orElseThrow().content();
      requests.add(prompt);
      if (prompt.startsWith(failure)) {
        throw new IllegalStateException("model is down");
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
          "Review", text -> good ? "fine" : "fix it");
      String answer = answers.get(prompt.split(" ")[0].strip()).apply(prompt);
      chunks.accept(new ChatChunk.Content(answer.substring(0, 2)));
      chunks.accept(new ChatChunk.Content(answer.substring(2)));
      return completion(answer, List.of());
    }

    private static ChatCompletion completion(String text, List<ToolCall> calls) {
      return new ChatCompletion(text, TurnStatus.COMPLETED, new TokenUsage(1, 2),
          Duration.ofMillis(1), calls, null, null);
    }

    @Override
    public void cancelActive() {
      cancels++;
    }
  }
}
