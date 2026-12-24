package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.util.concurrent.Callable;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.AgentImportResult;
import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.PreviewAgentImportQuery;
import dev.localllm.harness.application.port.in.SaveAgentUseCase;
import dev.localllm.harness.application.port.in.ValidateAgentQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

/**
 * {@code harness agents import <file>}: creates an agent from a file, also from one of Claude Code.
 * A provider and a model the file does not tell are asked for on an interactive terminal.
 */
@Component
@Command(
    name = "import",
    mixinStandardHelpOptions = true,
    description = "Create an agent from a Markdown file, also from .claude/agents.")
public class AgentsImportCommand implements Callable<Integer> {

  @Parameters(index = "0", paramLabel = "FILE", description = "Agent file; it is not changed.")
  private Path file = Path.of("");

  @Option(names = "--scope", paramLabel = "SCOPE", converter = WorkflowScopeConverter.class,
      description = "project or global; project by default.")
  private WorkflowScope scope = WorkflowScope.PROJECT;

  @Option(names = "--provider", paramLabel = "ID", description = "Provider of the agent.")
  private @Nullable String provider;

  @Option(names = "--model", paramLabel = "MODEL", description = "Model of the provider.")
  private @Nullable String model;

  @Option(names = "--force", description = "Replace an agent of the same name.")
  private boolean force;

  private final PreviewAgentImportQuery previewAgentImportQuery;
  private final ValidateAgentQuery validateAgentQuery;
  private final SaveAgentUseCase saveAgentUseCase;
  private final AgentCliMapper mapper;
  private final ConsolePrompt prompt;
  private final AgentPrinter printer;
  private final AgentsDirectory directory;

  /**
   * Creates the command.
   *
   * @param previewAgentImportQuery reads the file
   * @param validateAgentQuery finds the mistakes
   * @param saveAgentUseCase writes the agent
   * @param mapper builds the commands and queries
   * @param prompt asks the person at the terminal
   * @param printer prints the result
   * @param directory directory whose agents are used
   */
  public AgentsImportCommand(PreviewAgentImportQuery previewAgentImportQuery,
      ValidateAgentQuery validateAgentQuery,
      SaveAgentUseCase saveAgentUseCase,
      AgentCliMapper mapper,
      ConsolePrompt prompt,
      AgentPrinter printer,
      AgentsDirectory directory) {
    this.previewAgentImportQuery = previewAgentImportQuery;
    this.validateAgentQuery = validateAgentQuery;
    this.saveAgentUseCase = saveAgentUseCase;
    this.mapper = mapper;
    this.prompt = prompt;
    this.printer = printer;
    this.directory = directory;
  }

  @Override
  public Integer call() {
    AgentImportResult preview = previewAgentImportQuery.execute(
        mapper.toImportCriteria(file.toAbsolutePath().normalize(), directory.path()));
    String name = preview.definition().name();
    String revision = preview.taken().stream().filter(agent -> agent.scope() == scope)
        .map(AgentImportResult.Taken::revision).findFirst().orElse(null);
    if (revision != null && !force) {
      printer.println("✗ Агент " + name + " (" + AgentPrinter.scope(scope)
          + ") уже есть; заменить его — с опцией --force");
      return ExitCode.SOFTWARE;
    }
    AgentDefinition agent = complete(preview.definition());
    if (agent == null) {
      printer.println("Укажите --provider и --model: в файле их нет, "
          + "а без терминала спросить их нельзя");
      return ExitCode.USAGE;
    }
    printer.println(name + ": " + agent.provider() + ", " + agent.model() + " — "
        + agent.description());
    printer.printProblems(name, scope, null,
        validateAgentQuery.execute(mapper.toValidateCriteria(agent, directory.path())));
    saveAgentUseCase.execute(mapper.toSaveCommand(agent, scope, directory.path(), revision));
    printer.println("Агент " + name + (revision == null ? " импортирован" : " заменён"));
    return ExitCode.OK;
  }

  /** Returns {@code null} if something is missing and there is nobody to ask. */
  private @Nullable AgentDefinition complete(AgentDefinition agent) {
    AgentOptions options = new AgentOptions();
    if (provider != null) {
      options.setProvider(provider);
    } else if (agent.provider().isBlank() && prompt.interactive()) {
      options.setProvider(prompt.require("Провайдер (список: harness providers): "));
    }
    if (model != null) {
      options.setModel(model);
    } else if (agent.model().isBlank() && prompt.interactive()) {
      options.setModel(prompt.require("Модель: "));
    }
    AgentDefinition complete = mapper.toChangedDefinition(agent, options, null);
    return complete.provider().isBlank() || complete.model().isBlank() ? null : complete;
  }
}
