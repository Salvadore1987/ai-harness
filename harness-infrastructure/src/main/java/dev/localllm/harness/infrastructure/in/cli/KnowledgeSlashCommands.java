package dev.localllm.harness.infrastructure.in.cli;

import java.util.ArrayList;
import java.util.List;

import org.jline.reader.impl.DefaultParser;
import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;
import picocli.CommandLine;

import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.dto.result.KnowledgeToggleResult;
import dev.localllm.harness.application.port.in.ListCollectionsQuery;
import dev.localllm.harness.application.port.in.ToggleKnowledgeUseCase;
import dev.localllm.harness.infrastructure.in.cli.handlers.PicocliExceptionHandler;
import dev.localllm.harness.infrastructure.in.cli.mapper.KnowledgeCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash command of the knowledge base: the switch of the session, and the subcommands of
 * {@link KnowledgeCommand} in its directory.
 */
@Component
public class KnowledgeSlashCommands {

  /** Usage of {@code /kb}. */
  static final String USAGE = """
      /kb [on | off]
        /kb add [--project] <имя> <путь>…
        /kb index <имя>
        /kb search <запрос>
        /kb export <имя> [файл] [--format jsonl] [--no-vectors]
        /kb import <файл>
        /kb remove <имя>""";
  /** First arguments of {@code /kb}, used for completion. */
  static final List<String> SUBCOMMANDS =
      List.of("on", "off", "list", "add", "index", "search", "export", "import", "remove");

  private static final String ON = "on";
  private static final String OFF = "off";
  private static final String SEARCH = "search";

  private final KnowledgeCommand command;
  private final ToggleKnowledgeUseCase toggleKnowledgeUseCase;
  private final ListCollectionsQuery listCollectionsQuery;
  private final PicocliExceptionHandler exceptionHandler;
  private final KnowledgeCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the commands.
   *
   * @param command the subcommands
   * @param toggleKnowledgeUseCase switches the knowledge base of the session
   * @param listCollectionsQuery gives the names for completion
   * @param exceptionHandler reports failures of the subcommands
   * @param mapper builds commands from the CLI state
   * @param terminal terminal to print to
   */
  public KnowledgeSlashCommands(KnowledgeCommand command,
      ToggleKnowledgeUseCase toggleKnowledgeUseCase, ListCollectionsQuery listCollectionsQuery,
      PicocliExceptionHandler exceptionHandler, KnowledgeCliMapper mapper, Terminal terminal) {
    this.command = command;
    this.toggleKnowledgeUseCase = toggleKnowledgeUseCase;
    this.listCollectionsQuery = listCollectionsQuery;
    this.exceptionHandler = exceptionHandler;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  /**
   * {@code /kb}: shows the switch and the collections, {@code /kb on|off} switches the session,
   * the rest are the subcommands of {@code harness kb}.
   *
   * @param session CLI state
   * @param argument the rest of the input
   */
  public void kb(SessionState session, String argument) {
    String[] parts = argument.split("\\s+", 2);
    if (argument.isEmpty()) {
      println(session.isKnowledgeEnabled()
          ? "База знаний включена (/kb off — выключить для этой сессии)"
          : "База знаний выключена для этой сессии (/kb on — включить)");
      run(session, List.of("list"));
    } else if (ON.equalsIgnoreCase(argument) || OFF.equalsIgnoreCase(argument)) {
      KnowledgeToggleResult result = toggleKnowledgeUseCase.execute(
          mapper.toToggleCommand(session, ON.equalsIgnoreCase(argument)));
      session.setKnowledgeEnabled(result.enabled());
      println(result.enabled()
          ? "База знаний включена для этой сессии"
          : "База знаний выключена для этой сессии: модель в ней не ищет, коллекции сохраняются");
    } else if (SEARCH.equals(parts[0]) && parts.length > 1) {
      // The query is taken as typed, with its quotes and dashes.
      run(session, List.of(SEARCH, "--", parts[1]));
    } else {
      run(session, new DefaultParser().parse(argument, argument.length()).words().stream()
          .map(KnowledgeSlashCommands::expandHome).toList());
    }
  }

  /**
   * Names of the collections the session sees.
   *
   * @param session CLI state
   * @return collection names
   */
  public List<String> completions(SessionState session) {
    return listCollectionsQuery.execute(mapper.toListCriteria(session.getWorkingDirectory()))
        .stream().map(KnowledgeCollectionResult::name).distinct().toList();
  }

  private void run(SessionState session, List<String> arguments) {
    List<String> all = new ArrayList<>(
        List.of("--cwd", session.getWorkingDirectory().toString()));
    all.addAll(arguments);
    new CommandLine(command)
        .setOut(terminal.writer())
        .setErr(terminal.writer())
        .setExecutionExceptionHandler(exceptionHandler)
        .setParameterExceptionHandler((error, _) -> {
          println("Формат: " + USAGE);
          return CommandLine.ExitCode.USAGE;
        })
        .execute(all.toArray(String[]::new));
  }

  /** No shell expands the home directory in the REPL. */
  private static String expandHome(String word) {
    return word.equals("~") || word.startsWith("~/")
        ? System.getProperty("user.home") + word.substring(1) : word;
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
