package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.util.List;
import java.util.Locale;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.InstructionFileResult;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.port.in.ListInstructionsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash commands about the rules of the project: {@code /init status}.
 */
@Component
public class ProjectSlashCommands {

  /** Usage of {@code /init}, shown in the help and on a wrong argument. */
  static final String INIT_USAGE = "/init status";

  private static final String STATUS = "status";

  private final ListInstructionsQuery listInstructionsQuery;
  private final ReplCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the commands.
   *
   * @param listInstructionsQuery lists the rules files for {@code /init status}
   * @param mapper builds queries from the CLI state
   * @param terminal terminal to print to
   */
  public ProjectSlashCommands(
      ListInstructionsQuery listInstructionsQuery, ReplCliMapper mapper, Terminal terminal) {
    this.listInstructionsQuery = listInstructionsQuery;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  /**
   * {@code /init status}: shows the {@code INIT.md} files the next turn uses.
   *
   * @param session CLI state
   * @param argument {@code status}
   */
  public void init(SessionState session, String argument) {
    if (!STATUS.equalsIgnoreCase(argument)) {
      println("Формат: " + INIT_USAGE);
      return;
    }
    List<InstructionFileResult> files =
        listInstructionsQuery.execute(mapper.toListInstructionsCriteria(session));
    PrintWriter writer = terminal.writer();
    if (files.isEmpty()) {
      writer.println("Правил нет: создайте ~/.harness/INIT.md для всех сессий или INIT.md в "
          + "папке проекта");
    } else {
      writer.println("Правила INIT.md в каждом ходе:");
      for (InstructionFileResult file : files) {
        writer.printf(Locale.ROOT, "  %-8s %s  %d симв.%s%n",
            file.scope() == InstructionScope.GLOBAL ? "общие" : "проекта", file.path(),
            file.chars(), file.truncated() ? " (обрезан до лимита)" : "");
      }
    }
    writer.flush();
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
