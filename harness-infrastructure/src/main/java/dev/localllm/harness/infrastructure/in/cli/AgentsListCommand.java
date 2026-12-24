package dev.localllm.harness.infrastructure.in.cli;

import java.util.concurrent.Callable;

import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;

import dev.localllm.harness.application.port.in.ListAgentsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.AgentCliMapper;

/**
 * {@code harness agents list}: the agents the directory sees, with their files.
 */
@Component
@Command(
    name = "list",
    mixinStandardHelpOptions = true,
    description = "List the global agents and those of the project.")
public class AgentsListCommand implements Callable<Integer> {

  private final ListAgentsQuery listAgentsQuery;
  private final AgentCliMapper mapper;
  private final AgentPrinter printer;
  private final AgentsDirectory directory;

  /**
   * Creates the command.
   *
   * @param listAgentsQuery lists the agents
   * @param mapper builds the commands and queries
   * @param printer prints the result
   * @param directory directory whose agents are used
   */
  public AgentsListCommand(ListAgentsQuery listAgentsQuery,
      AgentCliMapper mapper,
      AgentPrinter printer,
      AgentsDirectory directory) {
    this.listAgentsQuery = listAgentsQuery;
    this.mapper = mapper;
    this.printer = printer;
    this.directory = directory;
  }

  @Override
  public Integer call() {
    printer.printTable(listAgentsQuery.execute(mapper.toListCriteria(directory.path())));
    return ExitCode.OK;
  }
}
