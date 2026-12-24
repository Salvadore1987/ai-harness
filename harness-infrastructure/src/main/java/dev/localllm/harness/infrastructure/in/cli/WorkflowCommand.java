package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

import org.jline.terminal.Terminal;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.StartedWorkflowRunResult;
import dev.localllm.harness.application.dto.result.WorkflowResult;
import dev.localllm.harness.application.dto.result.WorkflowRunSummaryResult;
import dev.localllm.harness.application.dto.result.WorkflowSummaryResult;
import dev.localllm.harness.application.exception.WorkflowNotFoundException;
import dev.localllm.harness.application.exception.WorkflowNotRunnableException;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.NodeStatus;
import dev.localllm.harness.application.model.StoredAgent;
import dev.localllm.harness.application.model.WorkflowDefinition;
import dev.localllm.harness.application.model.WorkflowNode;
import dev.localllm.harness.application.model.WorkflowNodeType;
import dev.localllm.harness.application.model.WorkflowProblem;
import dev.localllm.harness.application.model.WorkflowRun;
import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.CancelWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.DecideWorkflowNodeUseCase;
import dev.localllm.harness.application.port.in.ExecuteWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.GetWorkflowQuery;
import dev.localllm.harness.application.port.in.GetWorkflowRunQuery;
import dev.localllm.harness.application.port.in.ListWorkflowRunsQuery;
import dev.localllm.harness.application.port.in.ListWorkflowsQuery;
import dev.localllm.harness.application.port.in.ResumeWorkflowRunUseCase;
import dev.localllm.harness.application.port.in.StartWorkflowRunUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.WorkflowCliMapper;
import dev.localllm.harness.infrastructure.in.shared.HarnessSubcommand;
import dev.localllm.harness.infrastructure.in.shared.WorkflowProblemTexts;

/**
 * {@code harness workflow}: the workflows of the directory and their runs; without a subcommand
 * it lists the workflows.
 *
 * <p>A run shows what it will send where and asks before it starts on a terminal. A decision is
 * asked on a terminal too; without one the command ends with {@link #WAITING_EXIT_CODE} and
 * prints the {@code resume} command that answers it. Ctrl+C cancels the run, which can be
 * resumed. Without a terminal the progress goes to stderr and stdout gets only the result.
 */
@Component
@Order(6)
@Command(
    name = "workflow",
    mixinStandardHelpOptions = true,
    description = "Workflows of agents: list, validate, run, runs, resume.")
public class WorkflowCommand implements Callable<Integer>, HarnessSubcommand {

  /** Exit code of a run that waits for a decision. */
  public static final int WAITING_EXIT_CODE = 3;

  private static final Set<String> YES = Set.of("y", "yes", "д", "да");
  private static final int MAX_INPUT_LENGTH = 60;
  private static final DateTimeFormatter STARTED_AT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT)
          .withZone(ZoneId.systemDefault());

  @Option(names = "--cwd",
      description = "Directory of the project, defaults to the current one.")
  private @Nullable Path workingDirectory;

  private final ListWorkflowsQuery listWorkflowsQuery;
  private final GetWorkflowQuery getWorkflowQuery;
  private final StartWorkflowRunUseCase startUseCase;
  private final ResumeWorkflowRunUseCase resumeUseCase;
  private final DecideWorkflowNodeUseCase decideUseCase;
  private final ExecuteWorkflowRunUseCase executeUseCase;
  private final CancelWorkflowRunUseCase cancelUseCase;
  private final GetWorkflowRunQuery getRunQuery;
  private final ListWorkflowRunsQuery listRunsQuery;
  private final WorkflowCliMapper mapper;
  private final ConsolePrompt prompt;
  private final Terminal terminal;
  private final PrintWriter diagnostics;

  /**
   * Creates the command.
   *
   * @param listWorkflowsQuery lists the workflows
   * @param getWorkflowQuery reads a workflow
   * @param startUseCase prepares a run
   * @param resumeUseCase prepares a stopped run to go on
   * @param decideUseCase answers a decision
   * @param executeUseCase runs the nodes
   * @param cancelUseCase cancels the run on Ctrl+C
   * @param getRunQuery reads a run
   * @param listRunsQuery lists the runs
   * @param mapper builds commands and queries
   * @param prompt asks before a run and for decisions
   * @param terminal terminal to print to
   */
  @Autowired
  public WorkflowCommand(ListWorkflowsQuery listWorkflowsQuery,
      GetWorkflowQuery getWorkflowQuery, StartWorkflowRunUseCase startUseCase,
      ResumeWorkflowRunUseCase resumeUseCase, DecideWorkflowNodeUseCase decideUseCase,
      ExecuteWorkflowRunUseCase executeUseCase, CancelWorkflowRunUseCase cancelUseCase,
      GetWorkflowRunQuery getRunQuery, ListWorkflowRunsQuery listRunsQuery,
      WorkflowCliMapper mapper, ConsolePrompt prompt, Terminal terminal) {
    this(listWorkflowsQuery, getWorkflowQuery, startUseCase, resumeUseCase, decideUseCase,
        executeUseCase, cancelUseCase, getRunQuery, listRunsQuery, mapper, prompt, terminal,
        System.err);
  }

  WorkflowCommand(ListWorkflowsQuery listWorkflowsQuery,
      GetWorkflowQuery getWorkflowQuery, StartWorkflowRunUseCase startUseCase,
      ResumeWorkflowRunUseCase resumeUseCase, DecideWorkflowNodeUseCase decideUseCase,
      ExecuteWorkflowRunUseCase executeUseCase, CancelWorkflowRunUseCase cancelUseCase,
      GetWorkflowRunQuery getRunQuery, ListWorkflowRunsQuery listRunsQuery,
      WorkflowCliMapper mapper, ConsolePrompt prompt, Terminal terminal,
      PrintStream diagnostics) {
    this.listWorkflowsQuery = listWorkflowsQuery;
    this.getWorkflowQuery = getWorkflowQuery;
    this.startUseCase = startUseCase;
    this.resumeUseCase = resumeUseCase;
    this.decideUseCase = decideUseCase;
    this.executeUseCase = executeUseCase;
    this.cancelUseCase = cancelUseCase;
    this.getRunQuery = getRunQuery;
    this.listRunsQuery = listRunsQuery;
    this.mapper = mapper;
    this.prompt = prompt;
    this.terminal = terminal;
    this.diagnostics = new PrintWriter(diagnostics, true, StandardCharsets.UTF_8);
  }

  @Override
  public Integer call() {
    return list();
  }

  /**
   * {@code workflow list}: the workflows the directory sees.
   *
   * @return exit code
   */
  @Command(name = "list", mixinStandardHelpOptions = true,
      description = "List the global workflows and those of the project.")
  public int list() {
    List<WorkflowSummaryResult> workflows =
        listWorkflowsQuery.execute(mapper.toListCriteria(directory()));
    if (workflows.isEmpty()) {
      println("Workflow нет: файлы <имя>.yml лежат в ~/.harness/workflows "
          + "и в .harness/workflows проекта");
      return ExitCode.OK;
    }
    TextTable table = new TextTable(List.of(TextTable.Column.left("ИМЯ"),
        TextTable.Column.left("ОБЛАСТЬ"), TextTable.Column.right("ПРОБЛЕМ"),
        TextTable.Column.left("ОПИСАНИЕ")));
    for (WorkflowSummaryResult workflow : workflows) {
      String error = workflow.error();
      table.addRow(workflow.name(), scope(workflow.scope()),
          error == null ? String.valueOf(workflow.problems()) : "—",
          error == null ? Objects.requireNonNullElse(workflow.description(), "")
              : "файл не читается: " + error);
    }
    table.lines().forEach(this::println);
    return ExitCode.OK;
  }

  /**
   * {@code workflow validate}: the mistakes of the graph.
   *
   * @param name workflow name
   * @return exit code, a failure if there are mistakes
   */
  @Command(name = "validate", mixinStandardHelpOptions = true,
      description = "Check the rules of a workflow; providers and models are checked by run.")
  public int validate(
      @Parameters(paramLabel = "NAME", description = "Workflow name.") String name) {
    WorkflowResult workflow = find(name);
    if (workflow.definition() == null) {
      println("✗ Файл не читается: " + workflow.error());
      return ExitCode.SOFTWARE;
    }
    if (workflow.problems().isEmpty()) {
      println("✓ В workflow " + name + " ошибок нет");
      return ExitCode.OK;
    }
    printProblems(workflow.problems(), this::println);
    return ExitCode.SOFTWARE;
  }

  /**
   * {@code workflow run}: shows what the nodes may do, asks on a terminal and runs the workflow.
   *
   * @param name workflow name
   * @param input task of the run
   * @param confirmed whether to skip the question
   * @return exit code: 0 for a completed run, {@link #WAITING_EXIT_CODE} for a waiting one
   */
  @Command(name = "run", mixinStandardHelpOptions = true,
      description = "Run a workflow with a task.")
  public int run(
      @Parameters(paramLabel = "NAME", description = "Workflow name.") String name,
      @Option(names = {"-p", "--prompt"}, required = true, paramLabel = "TASK",
          description = "Task of the run, {{input}} of the prompts.") String input,
      @Option(names = {"-y", "--yes"}, description = "Do not ask for confirmation.")
      boolean confirmed) {
    WorkflowResult workflow = find(name);
    WorkflowDefinition definition = workflow.definition();
    if (definition == null) {
      progress("✗ Файл не читается: " + workflow.error());
      return ExitCode.SOFTWARE;
    }
    printSummary(workflow.scope(), definition, workflow.agents());
    if (!confirmed && prompt.interactive()
        && !YES.contains(prompt.ask("Запустить? [y/N] ").toLowerCase(Locale.ROOT))) {
      progress("Отменено");
      return ExitCode.OK;
    }
    StartedWorkflowRunResult started;
    try {
      started = startUseCase.execute(mapper.toStartCommand(name, directory(), input));
    } catch (WorkflowNotRunnableException e) {
      if (e.getProblems().isEmpty()) {
        throw e;
      }
      progress("✗ Workflow " + name + " нельзя запустить:");
      printProblems(e.getProblems(), this::progress);
      return ExitCode.SOFTWARE;
    }
    started.warnings().forEach(
        warning -> progress("⚠ " + WorkflowProblemTexts.describe(warning)));
    progress("Запуск " + started.runId());
    return drive(started.runId());
  }

  /**
   * {@code workflow runs}: the runs of the directory, the newest first.
   *
   * @return exit code
   */
  @Command(name = "runs", mixinStandardHelpOptions = true,
      description = "List the runs of the directory.")
  public int runs() {
    List<WorkflowRunSummaryResult> runs =
        listRunsQuery.execute(mapper.toListRunsCriteria(directory()));
    if (runs.isEmpty()) {
      println("Запусков нет: workflow run <имя> -p <задача>");
      return ExitCode.OK;
    }
    TextTable table = new TextTable(List.of(TextTable.Column.left("ID"),
        TextTable.Column.left("WORKFLOW"), TextTable.Column.left("СТАТУС"),
        TextTable.Column.left("НАЧАТ"), TextTable.Column.left("ЗАДАЧА")));
    for (WorkflowRunSummaryResult run : runs) {
      table.addRow(run.runId().toString(), run.workflowName(), status(run.status()),
          STARTED_AT.format(run.startedAt()), shorten(run.input()));
    }
    table.lines().forEach(this::println);
    return ExitCode.OK;
  }

  /**
   * {@code workflow resume}: goes on with a stopped run, or answers the decision it waits for.
   *
   * @param runId the run
   * @param outcome the outcome of the waiting decision, {@code null} to ask
   * @param comment what the next nodes should know about the decision
   * @param reload whether to take the workflow file as it is now
   * @return exit code as of {@link #run}
   */
  @Command(name = "resume", mixinStandardHelpOptions = true,
      description = "Go on with a stopped run or answer its decision.")
  public int resume(
      @Parameters(paramLabel = "RUN", converter = WorkflowRunIdConverter.class,
          description = "Run id from 'workflow runs'.") WorkflowRunId runId,
      @Option(names = "--outcome", paramLabel = "OUTCOME",
          description = "Outcome of the decision the run waits for.") @Nullable String outcome,
      @Option(names = "--comment", defaultValue = "", paramLabel = "TEXT",
          description = "Comment to the decision.") String comment,
      @Option(names = "--reload", description = "Go on with the workflow file as it is now, not "
          + "with the copy of the run; the nodes the run has entered must stay.") boolean reload) {
    WorkflowRun run = getRunQuery.execute(mapper.toGetRunCriteria(runId)).run();
    if (run.status() == WorkflowRunStatus.WAITING && reload) {
      progress("✗ --reload нельзя, пока запуск ждёт решения: сначала ответьте на него");
      return ExitCode.USAGE;
    }
    if (run.status() == WorkflowRunStatus.WAITING) {
      if (outcome != null) {
        decideUseCase.execute(mapper.toDecideCommand(
            runId, run.waiting().getFirst(), outcome, comment));
      } else if (!answer(runId)) {
        return waiting(runId);
      }
      return drive(runId);
    }
    if (outcome != null) {
      progress("✗ --outcome нужен только запуску, который ждёт решения; этот — "
          + status(run.status()));
      return ExitCode.USAGE;
    }
    restartedAgents(run).forEach(node -> progress("⚠ Узел " + node
        + " начнётся заново; файлы, которые он успел изменить, не откатываются"));
    resumeUseCase.execute(mapper.toResumeCommand(runId, reload));
    return drive(runId);
  }

  /** Agents that resuming starts again after they were stopped in the middle of their work. */
  private static List<String> restartedAgents(WorkflowRun run) {
    return run.active().stream().filter(node -> run.nodes().containsKey(node)
        && run.definitionOf(node).type() == WorkflowNodeType.AGENT
        && run.node(node).status() != NodeStatus.COMPLETED).toList();
  }

  /** Executes a prepared run and answers its decisions while a person is there. */
  private int drive(WorkflowRunId id) {
    WorkflowRunSummaryResult result = execute(id);
    while (result.status() == WorkflowRunStatus.WAITING) {
      if (!answer(id)) {
        return waiting(id);
      }
      result = execute(id);
    }
    return switch (result.status()) {
      case COMPLETED -> {
        if (!prompt.interactive()) {
          println(Objects.requireNonNullElse(result.result(), ""));
        }
        progress("✓ Запуск завершён");
        yield ExitCode.OK;
      }
      case CANCELLED -> {
        progress("⏹ Запуск отменён. Продолжить: harness workflow resume " + id);
        yield ExitCode.SOFTWARE;
      }
      default -> {
        progress("✗ Запуск остановлен. Продолжить: harness workflow resume " + id);
        yield ExitCode.SOFTWARE;
      }
    };
  }

  private WorkflowRunSummaryResult execute(WorkflowRunId id) {
    Terminal.SignalHandler previous = terminal.handle(Terminal.Signal.INT,
        signal -> cancelUseCase.execute(mapper.toCancelCommand(id)));
    try {
      return executeUseCase.execute(mapper.toExecuteCommand(id));
    } finally {
      terminal.handle(Terminal.Signal.INT, previous);
    }
  }

  /**
   * Asks a person for the outcome of the waiting decision and stores it.
   *
   * @return whether the decision was made; not without a terminal or an answer
   */
  private boolean answer(WorkflowRunId id) {
    if (!prompt.interactive()) {
      return false;
    }
    WorkflowRun run = getRunQuery.execute(mapper.toGetRunCriteria(id)).run();
    String node = run.waiting().getFirst();
    List<String> outcomes = List.copyOf(run.definitionOf(node).outcomes().keySet());
    progress("? " + node + ": " + run.node(node).question());
    for (int i = 0; i < outcomes.size(); i++) {
      progress("  " + (i + 1) + " — " + outcomes.get(i));
    }
    try {
      String outcome = chooseOutcome(outcomes);
      if (outcome == null) {
        return false;
      }
      String comment = prompt.ask("Комментарий (Enter — без него): ");
      decideUseCase.execute(mapper.toDecideCommand(id, node, outcome, comment));
      return true;
    } catch (InputCancelledException e) {
      return false;
    }
  }

  private @Nullable String chooseOutcome(List<String> outcomes) {
    String answer = prompt.ask("Исход (номер или имя, Enter — решить позже): ");
    while (!answer.isEmpty()) {
      String chosen = outcomes.contains(answer) ? answer : byNumber(outcomes, answer);
      if (chosen != null) {
        return chosen;
      }
      answer = prompt.ask("Нет такого исхода, ещё раз: ");
    }
    return null;
  }

  private static @Nullable String byNumber(List<String> outcomes, String answer) {
    try {
      int index = Integer.parseInt(answer) - 1;
      return index >= 0 && index < outcomes.size() ? outcomes.get(index) : null;
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private int waiting(WorkflowRunId id) {
    WorkflowRun run = getRunQuery.execute(mapper.toGetRunCriteria(id)).run();
    String node = run.waiting().getFirst();
    progress("⏸ Запуск ждёт решения " + node + ": " + run.node(node).question());
    progress("Продолжить: harness workflow resume " + id + " --outcome <"
        + String.join("|", run.definitionOf(node).outcomes().keySet())
        + "> [--comment <текст>]");
    return WAITING_EXIT_CODE;
  }

  /** Shows which providers get the project and which nodes may change it without asking. */
  private void printSummary(WorkflowScope scope, WorkflowDefinition definition,
      Map<String, StoredAgent> agents) {
    progress("Workflow " + definition.name() + " (" + scope(scope) + "), узлов: "
        + definition.nodes().size());
    Map<String, StringBuilder> byProvider = new LinkedHashMap<>();
    definition.nodes().forEach((id, node) -> {
      if (node.type() == WorkflowNodeType.AGENT) {
        AgentDefinition agent = agent(node, agents);
        StringBuilder nodes = byProvider.computeIfAbsent(
            String.valueOf(agent == null ? node.provider() : agent.provider()),
            provider -> new StringBuilder());
        nodes.append(nodes.isEmpty() ? "" : ", ").append(id)
            .append(node.agent() == null ? "" : agentNote(node, agent));
      }
    });
    progress("Данные проекта получат:");
    byProvider.forEach((provider, nodes) -> progress("  " + provider + " — " + nodes));
    List<String> changing = definition.nodes().entrySet().stream()
        .filter(entry -> entry.getValue().changesFiles(agent(entry.getValue(), agents)))
        .map(entry -> "  " + entry.getKey() + " — " + changes(entry.getValue()))
        .toList();
    if (changing.isEmpty()) {
      progress("Ни один узел не меняет файлы и не выполняет команды");
    } else {
      progress("Без вопросов меняют файлы и выполняют команды:");
      changing.forEach(this::progress);
    }
  }

  private static String agentNote(WorkflowNode node, @Nullable AgentDefinition agent) {
    return " (агент " + node.agent() + (node.changesFiles(agent) ? ")" : ", только читает)");
  }

  private static String changes(WorkflowNode node) {
    return node.agent() == null ? String.join(", ", node.changingTools())
        : "агент " + node.agent() + ", все инструменты";
  }

  private static @Nullable AgentDefinition agent(WorkflowNode node,
      Map<String, StoredAgent> agents) {
    StoredAgent agent = node.agent() == null ? null : agents.get(node.agent());
    return agent == null ? null : agent.definition();
  }

  private static void printProblems(List<WorkflowProblem> problems,
      Consumer<String> out) {
    problems.forEach(problem -> out.accept("  • " + WorkflowProblemTexts.describe(problem)));
  }

  private WorkflowResult find(String name) {
    WorkflowScope scope = listWorkflowsQuery.execute(mapper.toListCriteria(directory())).stream()
        .filter(workflow -> workflow.name().equals(name))
        .map(WorkflowSummaryResult::scope)
        .findFirst()
        .orElseThrow(() -> new WorkflowNotFoundException(name));
    return getWorkflowQuery.execute(mapper.toGetCriteria(name, scope, directory()));
  }

  private Path directory() {
    return (workingDirectory == null ? Path.of("") : workingDirectory)
        .toAbsolutePath().normalize();
  }

  private static String scope(WorkflowScope scope) {
    return scope == WorkflowScope.GLOBAL ? "общий" : "проекта";
  }

  private static String status(WorkflowRunStatus status) {
    return switch (status) {
      case RUNNING -> "выполняется";
      case WAITING -> "ждёт решения";
      case COMPLETED -> "завершён";
      case FAILED -> "ошибка";
      case CANCELLED -> "отменён";
      case INTERRUPTED -> "прерван";
    };
  }

  private static String shorten(String text) {
    String line = text.replace('\n', ' ');
    return line.length() <= MAX_INPUT_LENGTH ? line
        : line.substring(0, MAX_INPUT_LENGTH - 1) + "…";
  }

  /** The progress of a run: on the terminal, or on stderr when stdout is redirected. */
  private void progress(String text) {
    if (prompt.interactive()) {
      println(text);
    } else {
      diagnostics.println(text);
    }
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
