package dev.localllm.harness.infrastructure.in.cli;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

import org.jline.terminal.Terminal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import picocli.CommandLine;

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
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.mapper.WorkflowApplicationMapper;
import dev.localllm.harness.application.model.AgentPolicy;
import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.model.ContextPolicy;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.TokenUsage;
import dev.localllm.harness.application.model.TurnStatus;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.service.AgentTurns;
import dev.localllm.harness.application.service.CancelWorkflowRunService;
import dev.localllm.harness.application.service.ContextMeter;
import dev.localllm.harness.application.service.DecideWorkflowNodeService;
import dev.localllm.harness.application.service.ExecuteWorkflowRunService;
import dev.localllm.harness.application.service.GetWorkflowQueryService;
import dev.localllm.harness.application.service.GetWorkflowRunQueryService;
import dev.localllm.harness.application.service.ListWorkflowRunsQueryService;
import dev.localllm.harness.application.service.ListWorkflowsQueryService;
import dev.localllm.harness.application.service.NodeExecutor;
import dev.localllm.harness.application.service.ResumeWorkflowRunService;
import dev.localllm.harness.application.service.StartWorkflowRunService;
import dev.localllm.harness.application.service.SystemPromptBuilder;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.application.service.WorkflowCatalog;
import dev.localllm.harness.application.service.WorkflowPreflight;
import dev.localllm.harness.application.service.WorkflowRunSlot;
import dev.localllm.harness.application.service.WorkflowRunner;
import dev.localllm.harness.application.service.WorkflowValidator;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.in.cli.handlers.CliErrorReporter;
import dev.localllm.harness.infrastructure.in.cli.handlers.FallbackErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.PicocliExceptionHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.WorkflowErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.mapper.WorkflowCliMapper;
import dev.localllm.harness.infrastructure.in.shared.WorkflowProblemTexts;
import dev.localllm.harness.infrastructure.out.console.ConsoleWorkflowOutputAdapter;
import dev.localllm.harness.infrastructure.out.workflow.LogWorkflowOutputAdapter;

import static org.assertj.core.api.Assertions.assertThat;

class WorkflowCommandTest {

  private static final Path CWD = Path.of("/work/project");
  private static final String MODEL = FakeModelCatalogPort.QWEN.name();
  private static final WorkflowNode PLAN = agent("Plan {{input}}", "approve", "read_file");
  private static final WorkflowNode APPROVE = new WorkflowNode(WorkflowNodeType.DECISION, null,
      null, false, List.of(), "Approve {{plan}}?",
      outcomes("approved", "code", "rework", "plan"), null, null, null);
  private static final WorkflowNode CODE = agent("Code {{plan}}", "end", "write_file");

  private final InMemoryWorkflowCatalogPort files = new InMemoryWorkflowCatalogPort();
  private final InMemoryAgentCatalogPort agents = new InMemoryAgentCatalogPort();
  private final InMemoryWorkflowRunPort runs = new InMemoryWorkflowRunPort();
  private final InMemoryKnowledgeCatalogPort knowledge = new InMemoryKnowledgeCatalogPort();
  private final FakeToolExecutorPort tools = new FakeToolExecutorPort("read_file", "write_file");
  private final ScriptedModel model = new ScriptedModel();
  private final ByteArrayOutputStream stderr = new ByteArrayOutputStream();
  private TestTerminals.Captured terminal = TestTerminals.interactive();
  private FakeConsolePrompt prompt = FakeConsolePrompt.answering();

  @BeforeEach
  void defineFeature() {
    define(new WorkflowDefinition("feature", "Plan and code", "plan",
        nodes("plan", PLAN, "approve", APPROVE, "code", CODE)));
  }

  @Test
  void run_OnTerminal_ShowsTheSummaryAsksAndDecides() {
    // Arrange
    prompt = FakeConsolePrompt.answering("y", "1", "keep it short");

    // Act
    int exitCode = shell("run", "feature", "-p", "a button");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(prompt.questions()).containsExactly("Запустить? [y/N] ",
        "Исход (номер или имя, Enter — решить позже): ", "Комментарий (Enter — без него): ");
    assertThat(terminal.plainText())
        .contains("Workflow feature (общий), узлов: 3", "  ollama — plan, code",
            "Без вопросов меняют файлы и выполняют команды:", "  code — write_file",
            "▶ plan · ollama/" + MODEL, "[plan] plan for a button", "✓ plan → done",
            "? approve: Approve plan for a button?", "  1 — approved", "  2 — rework",
            "[code] code for plan for a button",
            "✓ Запуск завершён");
    WorkflowRun run = runs.list().getFirst();
    assertThat(run.status()).isEqualTo(WorkflowRunStatus.COMPLETED);
    assertThat(run.node("approve").answer()).isEqualTo("keep it short");
    assertThat(terminal.plainText()).doesNotContain("workflow_outcome");
  }

  @Test
  void run_Agents_AreNamedInTheSummary() {
    // Arrange
    agents.save(WorkflowFixtures.agentDefinition("coder", null), null, null);
    agents.save(WorkflowFixtures.agentDefinition("reviewer", PermissionMode.PLAN), null, null);
    define(new WorkflowDefinition("agents", null, "code",
        nodes("code", WorkflowFixtures.agentNode("coder", outcomes("done", "review")),
            "review", WorkflowFixtures.agentNode("reviewer", outcomes("done", "end")))));
    prompt = FakeConsolePrompt.answering("n");

    // Act
    int exitCode = shell("run", "agents", "-p", "a button");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(terminal.plainText())
        .contains("  ollama — code (агент coder), review (агент reviewer, только читает)",
            "  code — агент coder, все инструменты")
        .doesNotContain("  review — ");
  }

  @Test
  void run_Declined_StartsNothing() {
    // Arrange
    prompt = FakeConsolePrompt.answering("n");

    // Act
    int exitCode = shell("run", "feature", "-p", "a button");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(runs.list()).isEmpty();
    assertThat(model.requests).isEmpty();
    assertThat(terminal.plainText()).contains("Отменено");
  }

  @Test
  void run_WithoutTerminal_WaitsAndResumeWithOutcomeEnds() {
    // Arrange
    terminal = TestTerminals.dumb();
    prompt = FakeConsolePrompt.piped("");

    // Act
    int waiting = shell("run", "feature", "-p", "a button");
    WorkflowRunId id = runs.list().getFirst().id();
    int done = shell("resume", id.toString(), "--outcome", "approved", "--comment", "go");

    // Assert
    assertThat(waiting).isEqualTo(WorkflowCommand.WAITING_EXIT_CODE);
    assertThat(stderr()).contains("Данные проекта получат:",
        "⏸ Запуск ждёт решения approve: Approve plan for a button?",
        "Продолжить: harness workflow resume " + id
            + " --outcome <approved|rework> [--comment <текст>]",
        "✓ Запуск завершён");
    assertThat(done).isZero();
    assertThat(terminal.plainText()).isEqualTo("code for plan for a button\n");
    assertThat(runs.find(id).orElseThrow().node("approve").answer()).isEqualTo("go");
  }

  @Test
  void run_CtrlC_CancelsAndResumeGoesOn() {
    // Arrange
    prompt = FakeConsolePrompt.answering("y");
    model.onStream = () -> terminal.terminal().raise(Terminal.Signal.INT);

    // Act
    int cancelled = shell("run", "feature", "-p", "a button");
    WorkflowRunId id = runs.list().getFirst().id();
    model.onStream = () -> { };
    prompt = FakeConsolePrompt.answering("approved", "");
    int done = shell("resume", id.toString());

    // Assert
    assertThat(cancelled).isOne();
    assertThat(done).isZero();
    // The fake model does not stop its stream, so the run stops before the next node.
    assertThat(terminal.plainText())
        .contains("⏹ Запуск отменён. Продолжить: harness workflow resume " + id,
            "? approve: Approve plan for a button?", "✓ Запуск завершён")
        .doesNotContain("начнётся заново");
    assertThat(runs.find(id).orElseThrow().status()).isEqualTo(WorkflowRunStatus.COMPLETED);
  }

  @Test
  void resume_FailedAgent_WarnsAndStartsItAgain() {
    // Arrange
    prompt = FakeConsolePrompt.answering("y");
    model.onStream = () -> {
      throw new IllegalStateException("model is down");
    };
    int failed = shell("run", "feature", "-p", "a button");
    WorkflowRunId id = runs.list().getFirst().id();
    model.onStream = () -> { };
    prompt = FakeConsolePrompt.answering("");

    // Act
    int waiting = shell("resume", id.toString());

    // Assert
    assertThat(failed).isOne();
    assertThat(waiting).isEqualTo(WorkflowCommand.WAITING_EXIT_CODE);
    assertThat(terminal.plainText()).contains("✗ plan: ошибка модели или инструмента",
        "  Подробности: model is down",
        "✗ Запуск остановлен. Продолжить: harness workflow resume " + id,
        "⚠ Узел plan начнётся заново; файлы, которые он успел изменить, не откатываются",
        "[plan] plan for a button");
  }

  @Test
  void resume_Reload_GoesOnWithTheFixedFile() {
    // Arrange
    prompt = FakeConsolePrompt.answering("y");
    model.onStream = () -> {
      throw new IllegalStateException("model is down");
    };
    shell("run", "feature", "-p", "a button");
    WorkflowRunId id = runs.list().getFirst().id();
    model.onStream = () -> { };
    prompt = FakeConsolePrompt.answering("");
    String revision = files.find(new WorkflowName("feature"), null).orElseThrow().revision();
    files.save(new WorkflowName("feature"), new WorkflowDefinition("feature", "Plan and code",
        "plan", nodes("plan", agent("Sketch {{input}}", "approve", "read_file"),
            "approve", APPROVE, "code", CODE)), null, revision);

    // Act
    int waiting = shell("resume", id.toString(), "--reload");

    // Assert
    assertThat(waiting).isEqualTo(WorkflowCommand.WAITING_EXIT_CODE);
    assertThat(runs.find(id).orElseThrow().definitionOf("plan").prompt())
        .isEqualTo("Sketch {{input}}");
  }

  @Test
  void resume_OutcomeForARunThatDoesNotWait_IsRefused() {
    // Arrange
    prompt = FakeConsolePrompt.answering("y", "1", "");
    shell("run", "feature", "-p", "a button");
    WorkflowRunId id = runs.list().getFirst().id();

    // Act
    int exitCode = shell("resume", id.toString(), "--outcome", "approved");

    // Assert
    assertThat(exitCode).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(terminal.plainText())
        .contains("✗ --outcome нужен только запуску, который ждёт решения; этот — завершён");
  }

  @Test
  void run_DecisionLeftForLater_EndsWaiting() {
    // Arrange
    prompt = FakeConsolePrompt.answering("y", "maybe", "");

    // Act
    int exitCode = shell("run", "feature", "-p", "a button");

    // Assert
    assertThat(exitCode).isEqualTo(WorkflowCommand.WAITING_EXIT_CODE);
    assertThat(prompt.questions()).contains("Нет такого исхода, ещё раз: ");
    assertThat(runs.list().getFirst().status()).isEqualTo(WorkflowRunStatus.WAITING);
  }

  @Test
  void run_UnknownModel_PrintsTheProblemsAndStartsNothing() {
    // Arrange
    define(new WorkflowDefinition("other", null, "a",
        nodes("a", new WorkflowNode(WorkflowNodeType.AGENT, "ollama", "qwen9", false, List.of(),
            "Work", outcomes("done", "end"), null, null, null))));

    // Act
    int exitCode = shell("run", "other", "-p", "x", "--yes");

    // Assert
    assertThat(exitCode).isOne();
    assertThat(terminal.plainText()).contains("✗ Workflow other нельзя запустить:",
        "  • a: у провайдера нет модели");
    assertThat(runs.list()).isEmpty();
  }

  @Test
  void listValidateAndRuns_PrintTheWorkflowsTheProblemsAndTheRuns() {
    // Arrange
    files.addBroken("broken", "bad yaml");
    define(new WorkflowDefinition("loose", null, "a",
        nodes("a", agent("Work", "nowhere"))));
    prompt = FakeConsolePrompt.answering("y", "");
    shell("run", "feature", "-p", "a button");

    // Act
    int listed = shell("list");
    int valid = shell("validate", "feature");
    int invalid = shell("validate", "loose");
    int unknown = shell("validate", "missing");
    int listedRuns = shell("runs");

    // Assert
    assertThat(List.of(listed, valid, invalid, unknown, listedRuns))
        .containsExactly(0, 0, 1, 1, 0);
    assertThat(terminal.plainText())
        .containsPattern("broken +общий +— +файл не читается: bad yaml")
        .containsPattern("feature +общий +0 +Plan and code")
        .contains("✓ В workflow feature ошибок нет",
            "  • a: исход ведёт к несуществующему узлу (nowhere)",
            "✗ Нет workflow с таким именем: список — harness workflow list")
        .containsPattern(runs.list().getFirst().id()
            + " +feature +ждёт решения +\\S+ \\S+ +a button");
  }

  @Test
  void describe_EveryRule_HasAText() {
    // Act
    List<String> texts = new ArrayList<>();
    for (WorkflowProblem.Kind kind : WorkflowProblem.Kind.values()) {
      texts.add(WorkflowProblemTexts.describe(new WorkflowProblem(kind, null, null)));
    }

    // Assert
    assertThat(texts).doesNotHaveDuplicates()
        .allSatisfy(text -> assertThat(text).doesNotContain("_"));
  }

  private int shell(String... arguments) {
    List<String> all = new ArrayList<>(List.of("--cwd", CWD.toString()));
    all.addAll(List.of(arguments));
    CliErrorReporter reporter = new CliErrorReporter(
        List.of(new WorkflowErrorHandler(), new FallbackErrorHandler()), terminal.terminal());
    return new CommandLine(command())
        .setExecutionExceptionHandler(new PicocliExceptionHandler(reporter))
        .execute(all.toArray(String[]::new));
  }

  /** A new process: the slot of the run is not shared between commands. */
  private WorkflowCommand command() {
    WorkflowApplicationMapper mapper = Mappers.getMapper(WorkflowApplicationMapper.class);
    AgentApplicationMapper agentMapper = Mappers.getMapper(AgentApplicationMapper.class);
    WorkflowCatalog catalog = new WorkflowCatalog(new FakeProjectDirectoryPort());
    WorkflowValidator validator = WorkflowFixtures.validator(agents);
    FakeAgentEnginePort engine = new FakeAgentEnginePort();
    FakeProviderCatalogPort providers =
        new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA);
    FakeModelCatalogPort models = new FakeModelCatalogPort(FakeModelCatalogPort.QWEN);
    WorkflowRunSlot slot = new WorkflowRunSlot(runs, model, engine, new TurnCancellation());
    WorkflowPreflight preflight =
        new WorkflowPreflight(validator, providers, models, tools, knowledge.catalog(),
            agentMapper);
    NodeExecutor executor = new NodeExecutor(new AgentTurns(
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
    WorkflowRunner runner = new WorkflowRunner(slot, executor, runs,
        new ConsoleWorkflowOutputAdapter(terminal.terminal(), new LogWorkflowOutputAdapter()),
        Clock.systemUTC());
    return new WorkflowCommand(
        new ListWorkflowsQueryService(catalog, files, validator, mapper),
        new GetWorkflowQueryService(catalog, files, validator, mapper),
        new StartWorkflowRunService(catalog, files, preflight, slot, Clock.systemUTC()),
        new ResumeWorkflowRunService(catalog, files, preflight, slot),
        new DecideWorkflowNodeService(slot, Clock.systemUTC()),
        new ExecuteWorkflowRunService(runner, mapper),
        new CancelWorkflowRunService(slot, runs, Clock.systemUTC()),
        new GetWorkflowRunQueryService(runs), new ListWorkflowRunsQueryService(runs, mapper),
        Mappers.getMapper(WorkflowCliMapper.class), prompt, terminal.terminal(),
        new PrintStream(stderr, true, StandardCharsets.UTF_8));
  }

  private String stderr() {
    return stderr.toString(StandardCharsets.UTF_8);
  }

  private void define(WorkflowDefinition definition) {
    files.save(new WorkflowName(definition.name()), definition, null, null);
  }

  private static WorkflowNode agent(String prompt, String target, String... tools) {
    return new WorkflowNode(WorkflowNodeType.AGENT, "ollama", MODEL, false, List.of(tools),
        prompt, outcomes("done", target), null, null, null);
  }

  private static Map<String, List<String>> outcomes(String... namesAndTargets) {
    Map<String, List<String>> outcomes = new LinkedHashMap<>();
    for (int i = 0; i < namesAndTargets.length; i += 2) {
      outcomes.put(namesAndTargets[i], List.of(namesAndTargets[i + 1]));
    }
    return outcomes;
  }

  private static Map<String, WorkflowNode> nodes(Object... idsAndNodes) {
    Map<String, WorkflowNode> nodes = new LinkedHashMap<>();
    for (int i = 0; i < idsAndNodes.length; i += 2) {
      nodes.put((String) idsAndNodes[i], (WorkflowNode) idsAndNodes[i + 1]);
    }
    return nodes;
  }

  /** Answers with the prompt in lower case: {@code Plan x} gives {@code plan for x}. */
  private static final class ScriptedModel implements ChatModelPort {

    private final List<String> requests = new ArrayList<>();
    private Runnable onStream = () -> { };

    @Override
    public ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunks) {
      String prompt = request.messages().stream()
          .filter(message -> message.role() == Role.USER).findFirst().orElseThrow().content();
      requests.add(prompt);
      onStream.run();
      String[] words = prompt.split(" ", 2);
      String answer = words[0].toLowerCase(Locale.ROOT) + " for " + words[1];
      chunks.accept(new ChatChunk.Content(answer.substring(0, 3)));
      chunks.accept(new ChatChunk.Content(answer.substring(3)));
      return new ChatCompletion(answer, TurnStatus.COMPLETED, new TokenUsage(10, 5),
          Duration.ofMillis(1), List.of(), null, null);
    }

    @Override
    public void cancelActive() {
      // The run checks its cancellation itself.
    }
  }
}
