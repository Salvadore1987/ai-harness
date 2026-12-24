package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.AgentAutostartResult;
import dev.localllm.harness.application.port.in.ListAgentsQuery;
import dev.localllm.harness.application.port.in.ToggleAgentAutostartUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash command of the agents: the list and the autostart switch of the session.
 */
@Component
public class AgentCatalogSlashCommands {

  /** Usage of {@code /agents}. */
  static final String USAGE = "/agents [auto on|off]";
  /** Next arguments by the words before them, used for completion. */
  static final Map<String, List<String>> ARGUMENTS =
      Map.of("/agents", List.of("auto"), "/agents auto", List.of("on", "off"));

  private final ListAgentsQuery listAgentsQuery;
  private final ToggleAgentAutostartUseCase toggleAutostartUseCase;
  private final ReplCliMapper mapper;
  private final AgentPrinter printer;
  private final Terminal terminal;

  /**
   * Creates the command.
   *
   * @param listAgentsQuery lists the agents of the session
   * @param toggleAutostartUseCase switches the autostart of the session
   * @param mapper builds queries from the CLI state
   * @param printer prints the table
   * @param terminal terminal to print to
   */
  public AgentCatalogSlashCommands(ListAgentsQuery listAgentsQuery,
      ToggleAgentAutostartUseCase toggleAutostartUseCase, ReplCliMapper mapper,
      AgentPrinter printer, Terminal terminal) {
    this.listAgentsQuery = listAgentsQuery;
    this.toggleAutostartUseCase = toggleAutostartUseCase;
    this.mapper = mapper;
    this.printer = printer;
    this.terminal = terminal;
  }

  /**
   * {@code /agents}: lists the agents the session sees and shows the autostart switch,
   * {@code /agents auto on|off} changes it.
   *
   * @param session CLI state
   * @param argument the rest of the input
   */
  public void agents(SessionState session, String argument) {
    switch (argument.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ")) {
      case "" -> {
        printer.printTable(listAgentsQuery.execute(mapper.toListAgentsCriteria(session)));
        println(session.isAgentAutostart()
            ? "Автозапуск включён: агент, выбранный моделью, стартует без вопроса"
                + " (/agents auto off — выключить)"
            : "Автозапуск выключен: об агенте, выбранном моделью, harness спросит"
                + " (/agents auto on — включить)");
      }
      case "auto on" -> toggle(session, true);
      case "auto off" -> toggle(session, false);
      default -> println("Использование: " + USAGE);
    }
  }

  private void toggle(SessionState session, boolean enabled) {
    AgentAutostartResult result = toggleAutostartUseCase.execute(
        mapper.toToggleAgentAutostartCommand(session, enabled));
    session.setAgentAutostart(result.enabled());
    println(result.enabled()
        ? "Автозапуск агентов включён для этой сессии"
        : "Автозапуск агентов выключен для этой сессии");
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
