package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.util.List;
import java.util.Locale;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ToolSummaryResult;
import dev.localllm.harness.application.port.in.ListToolsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash commands about the agent: {@code /mode} and {@code /tools}.
 */
@Component
public class AgentSlashCommands {

  /** Why a project has no chat mode while the model can call tools. */
  static final String CHAT_REFUSED = "В проекте режим chat — только для моделей без "
      + "инструментов. "
      + "Чтобы модель ничего не меняла, выберите режим plan; manual спрашивает перед каждым "
      + "изменением";

  private static final int DESCRIPTION_LENGTH = 90;

  private final ListToolsQuery listToolsQuery;
  private final ReplCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the commands.
   *
   * @param listToolsQuery lists the tools for {@code /tools}
   * @param mapper builds queries from the CLI state
   * @param terminal terminal to print to
   */
  public AgentSlashCommands(ListToolsQuery listToolsQuery, ReplCliMapper mapper,
      Terminal terminal) {
    this.listToolsQuery = listToolsQuery;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  /**
   * {@code /mode [plan|manual|accept-edits|auto]}: shows or changes what the model may do
   * without asking.
   *
   * @param session CLI state
   * @param argument name of the mode, or empty to show the current one
   */
  public void mode(SessionState session, String argument) {
    if (argument.isEmpty()) {
      println("Режим: " + session.getMode().label());
      return;
    }
    SessionMode requested = SessionMode.find(argument).orElse(null);
    if (requested == null) {
      println("Использование: /mode " + SessionMode.AGENT_MODES);
      return;
    }
    if (requested == SessionMode.CHAT && session.defaultMode() != SessionMode.CHAT) {
      println(CHAT_REFUSED);
      return;
    }
    if (requested != SessionMode.CHAT && !session.isToolsSupported()) {
      println("Модель " + session.getModel() + " не поддерживает инструменты; режим "
          + requested.label() + " недоступен. Выберите модель с пометкой tools: /model");
      return;
    }
    session.setMode(requested);
    println("Режим: " + requested.label());
  }

  /**
   * {@code /tools [prefix]}: lists the tools available to the agent.
   *
   * @param argument name prefix, empty for all tools
   */
  public void tools(String argument) {
    List<ToolSummaryResult> tools = listToolsQuery.execute(mapper.toListToolsCriteria(argument));
    if (tools.isEmpty()) {
      println(argument.isEmpty() ? "Инструментов нет" : "Нет инструментов на " + argument);
      return;
    }
    int nameWidth = tools.stream().mapToInt(tool -> tool.name().length()).max().orElse(0);
    int sourceWidth = tools.stream().mapToInt(tool -> source(tool).length()).max().orElse(0);
    String format = "%-" + nameWidth + "s  %-" + sourceWidth + "s  %s%n";
    PrintWriter writer = terminal.writer();
    for (ToolSummaryResult tool : tools) {
      writer.printf(Locale.ROOT, format,
          tool.name(), source(tool), firstSentence(tool.description()));
    }
    writer.flush();
  }

  private static String source(ToolSummaryResult tool) {
    String server = tool.server();
    return server == null ? tool.source().name().toLowerCase(Locale.ROOT) : server;
  }

  private static String firstSentence(String description) {
    String line = description.strip().lines().findFirst().orElse("");
    int end = line.indexOf(". ");
    String sentence = end < 0 ? line : line.substring(0, end + 1);
    return sentence.length() <= DESCRIPTION_LENGTH
        ? sentence : sentence.substring(0, DESCRIPTION_LENGTH - 1) + "…";
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
