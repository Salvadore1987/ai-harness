package dev.localllm.harness.infrastructure.in.cli;

import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.AgentResult;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.DeleteAgentUseCase;
import dev.localllm.harness.application.port.in.GetAgentQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

/**
 * {@code harness agents remove <name>}: deletes the file of an agent, after asking on an
 * interactive terminal.
 */
@Component
@Command(
    name = "remove",
    mixinStandardHelpOptions = true,
    description = "Delete an agent.")
public class AgentsRemoveCommand implements Callable<Integer> {

  private static final Set<String> YES = Set.of("y", "yes", "д", "да");

  @Parameters(index = "0", paramLabel = "NAME", description = "Agent name.")
  private String name = "";

  @Option(names = "--scope", paramLabel = "SCOPE", converter = WorkflowScopeConverter.class,
      description = "project or global; by default the project agent, then the global one.")
  private @Nullable WorkflowScope scope;

  @Option(names = {"-y", "--yes"}, description = "Do not ask for confirmation.")
  private boolean confirmed;

  private final GetAgentQuery getAgentQuery;
  private final DeleteAgentUseCase deleteAgentUseCase;
  private final AgentCliMapper mapper;
  private final ConsolePrompt prompt;
  private final AgentPrinter printer;
  private final AgentsDirectory directory;

  /**
   * Creates the command.
   *
   * @param getAgentQuery reads the agent
   * @param deleteAgentUseCase deletes the agent
   * @param mapper builds the commands and queries
   * @param prompt asks the person at the terminal
   * @param printer prints the result
   * @param directory directory whose agents are used
   */
  public AgentsRemoveCommand(GetAgentQuery getAgentQuery,
      DeleteAgentUseCase deleteAgentUseCase,
      AgentCliMapper mapper,
      ConsolePrompt prompt,
      AgentPrinter printer,
      AgentsDirectory directory) {
    this.getAgentQuery = getAgentQuery;
    this.deleteAgentUseCase = deleteAgentUseCase;
    this.mapper = mapper;
    this.prompt = prompt;
    this.printer = printer;
    this.directory = directory;
  }

  @Override
  public Integer call() {
    AgentResult stored = getAgentQuery.execute(
        mapper.toGetCriteria(name, scope, directory.path()));
    WorkflowScope found = stored.scope();
    String agent = name + " (" + AgentPrinter.scope(found) + ")";
    if (!stored.workflows().isEmpty()) {
      printer.println("⚠ Агента используют workflow: "
          + String.join(", ", stored.workflows()));
    }
    if (!confirmed && prompt.interactive() && !YES.contains(
        prompt.ask("Удалить агента " + agent + "? [y/N] ").toLowerCase(Locale.ROOT))) {
      printer.println("Отменено");
      return ExitCode.OK;
    }
    deleteAgentUseCase.execute(mapper.toDeleteCommand(name, found, directory.path()));
    printer.println("Агент " + agent + " удалён");
    return ExitCode.OK;
  }
}
