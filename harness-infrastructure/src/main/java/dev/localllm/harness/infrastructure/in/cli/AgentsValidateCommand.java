package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.concurrent.Callable;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.AgentResult;
import dev.localllm.harness.application.dto.result.AgentSummaryResult;
import dev.localllm.harness.application.model.WorkflowScope;
import dev.localllm.harness.application.port.in.GetAgentQuery;
import dev.localllm.harness.application.port.in.ListAgentsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

/**
 * {@code harness agents validate [<name>]}: the mistakes of one agent or of all of them.
 */
@Component
@Command(
    name = "validate",
    mixinStandardHelpOptions = true,
    description = "Check an agent, or all agents of the directory.")
public class AgentsValidateCommand implements Callable<Integer> {

  @Parameters(index = "0", arity = "0..1", paramLabel = "NAME",
      description = "Agent name; all agents without it.")
  private @Nullable String name;

  private final ListAgentsQuery listAgentsQuery;
  private final GetAgentQuery getAgentQuery;
  private final AgentCliMapper mapper;
  private final AgentPrinter printer;
  private final AgentsDirectory directory;

  /**
   * Creates the command.
   *
   * @param listAgentsQuery lists the agents
   * @param getAgentQuery reads the agent
   * @param mapper builds the commands and queries
   * @param printer prints the result
   * @param directory directory whose agents are used
   */
  public AgentsValidateCommand(ListAgentsQuery listAgentsQuery,
      GetAgentQuery getAgentQuery,
      AgentCliMapper mapper,
      AgentPrinter printer,
      AgentsDirectory directory) {
    this.listAgentsQuery = listAgentsQuery;
    this.getAgentQuery = getAgentQuery;
    this.mapper = mapper;
    this.printer = printer;
    this.directory = directory;
  }

  @Override
  public Integer call() {
    if (name != null) {
      return validate(name, null) ? ExitCode.OK : ExitCode.SOFTWARE;
    }
    List<AgentSummaryResult> agents =
        listAgentsQuery.execute(mapper.toListCriteria(directory.path()));
    if (agents.isEmpty()) {
      printer.printTable(agents);
    }
    boolean usable = true;
    for (AgentSummaryResult agent : agents) {
      // An unreadable file may have a name no query accepts.
      usable &= agent.error() == null
          ? validate(agent.name(), agent.scope())
          : printer.printProblems(agent.name(), agent.scope(), agent.error(), List.of());
    }
    return usable ? ExitCode.OK : ExitCode.SOFTWARE;
  }

  private boolean validate(String agentName, @Nullable WorkflowScope scope) {
    AgentResult agent = getAgentQuery.execute(
        mapper.toGetCriteria(agentName, scope, directory.path()));
    return printer.printProblems(agent.name(), agent.scope(), agent.error(), agent.problems());
  }
}
