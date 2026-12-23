package dev.localllm.harness.infrastructure.in.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import picocli.CommandLine;

import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryAgentCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryWorkflowCatalogPort;
import dev.localllm.harness.application.fixture.WorkflowFixtures;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.WorkflowName;
import dev.localllm.harness.application.port.in.GetAgentQuery;
import dev.localllm.harness.application.port.in.ListAgentsQuery;
import dev.localllm.harness.application.port.in.SaveAgentUseCase;
import dev.localllm.harness.application.service.AgentCatalog;
import dev.localllm.harness.application.service.AgentValidator;
import dev.localllm.harness.application.service.DeleteAgentService;
import dev.localllm.harness.application.service.GetAgentQueryService;
import dev.localllm.harness.application.service.ListAgentsQueryService;
import dev.localllm.harness.application.service.SaveAgentService;
import dev.localllm.harness.application.service.WorkflowCatalog;
import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.in.cli.handlers.AgentErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.CliErrorReporter;
import dev.localllm.harness.infrastructure.in.cli.handlers.FallbackErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.InputErrorHandler;
import dev.localllm.harness.infrastructure.in.cli.handlers.PicocliExceptionHandler;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

import static org.assertj.core.api.Assertions.assertThat;

class AgentsCommandTest {

  private static final AgentName FLOW = new AgentName("flow");
  private static final AgentDefinition FULL = new AgentDefinition("flow", "d", "ollama", "m",
      true, List.of("review"), "role", PermissionMode.PLAN, MemoryScope.PROJECT,
      Map.of("color", "blue"));

  @TempDir
  private Path project;

  private final TestTerminals.Captured terminal = TestTerminals.interactive();
  private final InMemoryWorkflowCatalogPort workflows = new InMemoryWorkflowCatalogPort();
  private final InMemoryAgentCatalogPort port = new InMemoryAgentCatalogPort();
  private FakeConsolePrompt prompt = FakeConsolePrompt.piped("");

  @Test
  void add_AllOptions_CreatesAProjectAgent() throws IOException {
    // Arrange
    Path role = Files.writeString(project.resolve("role.md"), "Ты ревьюер.\n");

    // Act
    int exitCode = run("add", "flow", "--description", "Ревьюер", "--provider", "ollama",
        "--model", "m", "--skills", "review, ", "--thinking", "--prompt-file", role.toString(),
        "--permission-mode", "acceptEdits", "--memory", "user");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(agent(project)).isEqualTo(new AgentDefinition("flow", "Ревьюер", "ollama", "m",
        true, List.of("review"), "Ты ревьюер.\n", PermissionMode.ACCEPT_EDITS,
        MemoryScope.GLOBAL, Map.of()));
    assertThat(terminal.plainText()).contains("Агент flow создан", "✓ flow (проекта)")
        .doesNotContain("Роль не задана");
  }

  @Test
  void add_OnATerminal_AsksForWhatIsLeftOutAndReportsProblems() {
    // Arrange
    prompt = FakeConsolePrompt.answering("Ревьюер", "gone", "m");

    // Act
    int exitCode = run("add", "flow", "--scope", "global");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(agent(null).description()).isEqualTo("Ревьюер");
    assertThat(prompt.questions()).hasSize(3);
    assertThat(terminal.plainText())
        .contains("✗ flow (общий)", "  • провайдер не настроен (gone)", "Роль не задана");
  }

  @Test
  void add_WithoutATerminalOrAnAnswer_CreatesNothing() {
    // Act
    int piped = run("add", "flow", "--description", "d", "--provider", "ollama");
    prompt = FakeConsolePrompt.answering("d", "");
    int unanswered = run("add", "flow");

    // Assert
    assertThat(piped).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(unanswered).isEqualTo(1);
    assertThat(port.list(project)).isEmpty();
    assertThat(terminal.plainText()).contains("Укажите --description, --provider и --model",
        "Ввод прерван");
  }

  @ParameterizedTest
  @CsvSource({"add Bad_Name, Имя агента", "add taken, уже есть", "edit gone, Нет агента",
      "remove gone, Нет агента", "validate gone, Нет агента",
      "add new --prompt-file /no/such/file, Файл с ролью не прочитан"})
  void command_ThatCannotWork_ExplainsWhy(String line, String message) {
    // Arrange
    port.save(named("taken"), project, null);
    String[] words = (line + (line.startsWith("add")
        ? " --description d --provider ollama --model m" : "")).split(" ");

    // Act
    int exitCode = run(words);

    // Assert
    assertThat(exitCode).isEqualTo(1);
    assertThat(terminal.plainText()).contains("✗ ").contains(message);
    assertThat(port.list(project)).hasSize(1);
  }

  @Test
  void add_InAChatDirectory_SuggestsTheGlobalScope() {
    // Act
    int exitCode = runIn(FakeInstructionsPort.CHATS, "add", "flow", "--description", "d",
        "--provider", "ollama", "--model", "m");

    // Assert
    assertThat(exitCode).isEqualTo(1);
    assertThat(terminal.plainText()).contains("--scope global");
  }

  @Test
  void edit_OneOption_KeepsTheOtherFields() {
    // Arrange
    port.save(FULL, project, null);

    // Act
    int exitCode = run("edit", "flow", "--model", "other");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(agent(project)).isEqualTo(new AgentDefinition("flow", "d", "ollama", "other",
        true, List.of("review"), "role", PermissionMode.PLAN, MemoryScope.PROJECT,
        Map.of("color", "blue")));
  }

  @Test
  void edit_InheritNoneAndEmpty_RemoveTheFields() {
    // Arrange
    port.save(FULL, project, null);

    // Act
    int exitCode = run("edit", "flow", "--permission-mode", "inherit", "--memory", "none",
        "--no-thinking", "--skills", "");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(agent(project)).isEqualTo(new AgentDefinition("flow", "d", "ollama", "m", false,
        List.of(), "role", null, null, Map.of("color", "blue")));
  }

  @Test
  void edit_InvalidValuesOfTheFile_AreReplacedAndRemoved() {
    // Arrange
    port.save(new AgentDefinition("flow", "d", "ollama", "m", false, List.of(), "role", null,
        null, Map.of("permissionMode", "dontAsk", "memory", "local", "color", "blue")),
        project, null);

    // Act
    run("edit", "flow", "--permission-mode", "plan", "--memory", "none");

    // Assert
    assertThat(agent(project).permissionMode()).isEqualTo(PermissionMode.PLAN);
    assertThat(agent(project).extra()).containsOnlyKeys("color");
  }

  @ParameterizedTest
  @CsvSource({"--permission-mode, dontAsk", "--memory, local", "--scope, here"})
  void edit_UnknownValue_IsAUsageError(String option, String value) {
    // Arrange
    port.save(FULL, project, null);

    // Act & Assert
    assertThat(run("edit", "flow", option, value)).isEqualTo(CommandLine.ExitCode.USAGE);
    assertThat(agent(project)).isEqualTo(FULL);
  }

  @Test
  void edit_BrokenFile_TellsTheReason() {
    // Arrange
    port.addBroken("flow", "not YAML");

    // Act & Assert
    assertThat(run("edit", "flow", "--model", "x")).isEqualTo(1);
    assertThat(terminal.plainText()).contains("✗ flow (общий): файл не читается: not YAML");
  }

  @Test
  void remove_SameNameInBothScopes_TakesTheProjectOneFirst() {
    // Arrange
    port.save(FULL, project, null);
    port.save(FULL, null, null);
    prompt = FakeConsolePrompt.answering("n", "y");

    // Act
    run("remove", "flow");
    int afterRefusal = port.list(project).size();
    run("remove", "flow");
    int afterConsent = port.list(project).size();
    run("remove", "flow", "--scope", "global", "-y");

    // Assert
    assertThat(afterRefusal).isEqualTo(2);
    assertThat(afterConsent).isEqualTo(1);
    assertThat(port.find(FLOW, project)).isEmpty();
    assertThat(port.list(project)).isEmpty();
    assertThat(terminal.plainText()).contains("Отменено", "Агент flow (проекта) удалён",
        "Агент flow (общий) удалён");
  }

  @Test
  void remove_AgentOfAWorkflow_NamesTheWorkflowBeforeTheQuestion() {
    // Arrange
    port.save(FULL, project, null);
    workflows.save(new WorkflowName("feature"), WorkflowFixtures.workflow(
        "a", WorkflowFixtures.agentNode("flow", Map.of("done", List.of("end")))), null, null);
    prompt = FakeConsolePrompt.answering("n");

    // Act
    int exitCode = run("remove", "flow");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(terminal.plainText()).contains("⚠ Агента используют workflow: feature");
    assertThat(port.find(FLOW, project)).isPresent();
  }

  @Test
  void validate_AllAgents_FailsIfOneCannotBeUsed() {
    // Arrange
    port.save(new AgentDefinition("flow", "d", "ollama", "m", false, List.of("gone"), "", null,
        null, Map.of("tools", "Read")), project, null);
    port.save(named("good"), null, null);
    port.addBroken("My Agent", "bad name");

    // Act
    int all = run("validate");
    int good = run("validate", "good");
    int bad = run("validate", "flow");

    // Assert
    assertThat(List.of(all, good, bad)).containsExactly(1, 0, 1);
    assertThat(terminal.plainText()).contains("✗ My Agent (общий): файл не читается: bad name",
        "✗ flow (проекта):", "  • нет такого скилла (gone)", "  ⚠ поле не применяется (tools)",
        "✓ good (общий): ошибок нет");
  }

  @Test
  void agents_WithoutASubcommand_ListsThemWithTheirFiles() {
    // Arrange
    port.save(FULL, project, null);
    port.save(FULL, null, null);

    // Act
    int exitCode = run();

    // Assert
    assertThat(exitCode).isZero();
    assertThat(terminal.plainText())
        .containsPattern("flow +проекта +0 +d +" + project + "/.harness/agents/flow.md")
        .containsPattern("flow +общий, перекрыт +0 +d +/harness/agents/flow.md");
  }

  private AgentDefinition agent(Path directory) {
    return port.find(FLOW, directory).orElseThrow().definition();
  }

  private static AgentDefinition named(String name) {
    return new AgentDefinition(name, "d", "ollama", "m", false, List.of(), "role", null, null,
        Map.of());
  }

  private int run(String... args) {
    return runIn(project, args);
  }

  /** Builds the command line as {@link PicocliRunner} does, anew for every run. */
  private int runIn(Path workingDirectory, String... args) {
    AgentCatalog catalog = new AgentCatalog(port, new FakeProjectDirectoryPort());
    AgentValidator validator = new AgentValidator(
        new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA),
        new InMemorySkillCatalogPort().global("review", "d", "b").catalog());
    AgentApplicationMapper results = Mappers.getMapper(AgentApplicationMapper.class);
    ListAgentsQuery list = new ListAgentsQueryService(catalog, validator, results);
    GetAgentQuery get = new GetAgentQueryService(catalog, port, validator,
        new WorkflowCatalog(new FakeProjectDirectoryPort()), workflows, results);
    SaveAgentUseCase save = new SaveAgentService(catalog, port, validator, results);
    AgentCliMapper mapper = Mappers.getMapper(AgentCliMapper.class);
    AgentPrinter printer = new AgentPrinter(terminal.terminal());
    AgentsDirectory directory = new AgentsDirectory();
    AgentsCommand agents = new AgentsCommand(directory,
        new AgentsListCommand(list, mapper, printer, directory),
        new AgentsAddCommand(save, mapper, prompt, printer, directory),
        new AgentsEditCommand(get, save, mapper, printer, directory),
        new AgentsRemoveCommand(get, new DeleteAgentService(catalog, port), mapper, prompt,
            printer, directory),
        new AgentsValidateCommand(list, get, mapper, printer, directory));
    CommandLine commandLine = new CommandLine(agents);
    agents.subcommands().forEach(commandLine::addSubcommand);
    CliErrorReporter reporter = new CliErrorReporter(List.of(new InputErrorHandler(),
        new AgentErrorHandler(), new FallbackErrorHandler()), terminal.terminal());
    String[] line = new String[args.length + 2];
    line[0] = "--cwd";
    line[1] = workingDirectory.toString();
    System.arraycopy(args, 0, line, 2, args.length);
    return commandLine.setExecutionExceptionHandler(new PicocliExceptionHandler(reporter))
        .execute(line);
  }
}
