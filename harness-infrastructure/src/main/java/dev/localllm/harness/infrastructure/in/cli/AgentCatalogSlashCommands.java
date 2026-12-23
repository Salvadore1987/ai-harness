package dev.localllm.harness.infrastructure.in.cli;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListAgentsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash command of the agents: {@code /agents}.
 */
@Component
public class AgentCatalogSlashCommands {

  private final ListAgentsQuery listAgentsQuery;
  private final ReplCliMapper mapper;
  private final AgentPrinter printer;

  /**
   * Creates the command.
   *
   * @param listAgentsQuery lists the agents of the session
   * @param mapper builds queries from the CLI state
   * @param printer prints the table
   */
  public AgentCatalogSlashCommands(ListAgentsQuery listAgentsQuery, ReplCliMapper mapper,
      AgentPrinter printer) {
    this.listAgentsQuery = listAgentsQuery;
    this.mapper = mapper;
    this.printer = printer;
  }

  /**
   * {@code /agents}: lists the agents the session sees.
   *
   * @param session CLI state
   */
  public void agents(SessionState session) {
    printer.printTable(listAgentsQuery.execute(mapper.toListAgentsCriteria(session)));
  }
}
