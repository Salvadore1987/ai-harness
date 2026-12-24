package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.ExportedMemoryResult;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.dto.result.MemoryToggleResult;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.port.in.AddMemoryUseCase;
import dev.localllm.harness.application.port.in.DeleteMemoryUseCase;
import dev.localllm.harness.application.port.in.ExportMemoryUseCase;
import dev.localllm.harness.application.port.in.ListMemoryQuery;
import dev.localllm.harness.application.port.in.ToggleMemoryUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash commands of the long-term memory: {@code /memory}, {@code /remember} and
 * {@code /forget}.
 */
@Component
public class MemorySlashCommands {

  /** Usage of {@code /memory}. */
  static final String MEMORY_USAGE = "/memory [on | off | export [файл]]";
  /** Usage of {@code /remember}. */
  static final String REMEMBER_USAGE = "/remember [--project] <текст>";
  /** Usage of {@code /forget}. */
  static final String FORGET_USAGE = "/forget <id>";

  private static final String EXPORT = "export";
  private static final String ON = "on";
  private static final String OFF = "off";
  private static final String PROJECT_FLAG = "--project";

  private final ListMemoryQuery listMemoryQuery;
  private final AddMemoryUseCase addMemoryUseCase;
  private final DeleteMemoryUseCase deleteMemoryUseCase;
  private final ExportMemoryUseCase exportMemoryUseCase;
  private final ToggleMemoryUseCase toggleMemoryUseCase;
  private final ReplCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the commands.
   *
   * @param listMemoryQuery lists the entries of the session
   * @param addMemoryUseCase saves an entry
   * @param deleteMemoryUseCase removes an entry
   * @param exportMemoryUseCase exports the memory to Markdown
   * @param toggleMemoryUseCase switches the memory of the session
   * @param mapper builds commands from the CLI state
   * @param terminal terminal to print to
   */
  public MemorySlashCommands(ListMemoryQuery listMemoryQuery, AddMemoryUseCase addMemoryUseCase,
      DeleteMemoryUseCase deleteMemoryUseCase, ExportMemoryUseCase exportMemoryUseCase,
      ToggleMemoryUseCase toggleMemoryUseCase, ReplCliMapper mapper, Terminal terminal) {
    this.listMemoryQuery = listMemoryQuery;
    this.addMemoryUseCase = addMemoryUseCase;
    this.deleteMemoryUseCase = deleteMemoryUseCase;
    this.exportMemoryUseCase = exportMemoryUseCase;
    this.toggleMemoryUseCase = toggleMemoryUseCase;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  /**
   * {@code /memory}: lists the entries the session sees and whether it uses them, then those
   * of the agents;
   * {@code /memory on|off} switches the memory of the session, {@code /memory export [file]}
   * writes the entries to Markdown.
   *
   * @param session CLI state
   * @param argument empty, {@code on}, {@code off} or {@code export [file]}
   */
  public void memory(SessionState session, String argument) {
    String[] parts = argument.split("\\s+", 2);
    if (argument.isEmpty()) {
      printEntries(session, listMemoryQuery.execute(mapper.toListMemoryCriteria(session)));
    } else if (ON.equalsIgnoreCase(argument) || OFF.equalsIgnoreCase(argument)) {
      MemoryToggleResult result = toggleMemoryUseCase.execute(
          mapper.toToggleMemoryCommand(session, ON.equalsIgnoreCase(argument)));
      session.setMemoryEnabled(result.enabled());
      println(result.enabled()
          ? "Память включена для этой сессии"
          : "Память выключена для этой сессии: записи не попадают в промпт и сохраняются");
    } else if (EXPORT.equalsIgnoreCase(parts[0])) {
      ExportedMemoryResult result = exportMemoryUseCase.execute(
          mapper.toExportMemoryCommand(session, parts.length > 1 ? parts[1] : ""));
      println("Память экспортирована в " + result.file());
    } else {
      println("Формат: " + MEMORY_USAGE);
    }
  }

  /**
   * {@code /remember [--project] <text>}: saves a fact, global unless {@code --project}.
   *
   * @param session CLI state
   * @param argument the fact, optionally after {@code --project}
   */
  public void remember(SessionState session, String argument) {
    String[] parts = argument.split("\\s+", 2);
    boolean project = PROJECT_FLAG.equals(parts[0]);
    String text = project ? (parts.length > 1 ? parts[1] : "") : argument;
    if (text.isBlank()) {
      println("Формат: " + REMEMBER_USAGE);
      return;
    }
    MemoryEntryResult entry = addMemoryUseCase.execute(mapper.toAddMemoryCommand(
        session, project ? MemoryScope.PROJECT : MemoryScope.GLOBAL, text));
    println("Запомнено (" + scope(entry) + "): " + entry.shortId() + "  " + entry.text());
  }

  /**
   * {@code /forget <id>}: removes an entry by its full or short id.
   *
   * @param session CLI state
   * @param argument id of the entry
   */
  public void forget(SessionState session, String argument) {
    if (argument.isBlank()) {
      println("Формат: " + FORGET_USAGE);
      return;
    }
    MemoryEntryResult entry =
        deleteMemoryUseCase.execute(mapper.toDeleteMemoryCommand(argument));
    println("Забыто: " + entry.shortId() + "  " + entry.text());
  }

  private void printEntries(SessionState session, List<MemoryEntryResult> entries) {
    PrintWriter writer = terminal.writer();
    writer.println(session.isMemoryEnabled()
        ? "Память включена (/memory off — выключить для этой сессии)"
        : "Память выключена для этой сессии (/memory on — включить)");
    // The own entries of agents, under the name of each; an empty name for the shared ones.
    Map<String, List<MemoryEntryResult>> groups = entries.stream().collect(Collectors.groupingBy(
        entry -> Objects.toString(entry.agent(), ""), LinkedHashMap::new, Collectors.toList()));
    if (!groups.containsKey("")) {
      writer.println("Память пуста: " + REMEMBER_USAGE + " сохранит факт");
    }
    groups.forEach((agent, group) -> {
      writer.println(agent.isEmpty() ? "Память, которую видит эта сессия:"
          : "Память агента " + agent + ", видит только он:");
      for (MemoryEntryResult entry : group) {
        writer.printf(Locale.ROOT, "  %s  %-7s  %s%n", entry.shortId(), scope(entry),
            entry.text().replace("\n", " "));
      }
    });
    if (!entries.isEmpty()) {
      writer.println("Удалить запись: " + FORGET_USAGE);
    }
    writer.flush();
  }

  private static String scope(MemoryEntryResult entry) {
    return entry.scope() == MemoryScope.GLOBAL ? "общая" : "проекта";
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
