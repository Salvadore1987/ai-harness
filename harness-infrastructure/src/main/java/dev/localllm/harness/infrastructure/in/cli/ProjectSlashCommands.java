package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.InitProjectResult;
import dev.localllm.harness.application.dto.result.InstructionFileResult;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.port.in.ListInstructionsQuery;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash commands about the rules of the project: {@code /init status}.
 */
@Component
public class ProjectSlashCommands {

  /** Usage of {@code /init}, shown in the help and on a wrong argument. */
  static final String INIT_USAGE = "/init [status | --global]";

  private static final String STATUS = "status";
  private static final String GLOBAL = "--global";

  private final ListInstructionsQuery listInstructionsQuery;
  private final TurnExecutor turnExecutor;
  private final ReplCliMapper mapper;
  private final Path globalFile;
  private final Terminal terminal;

  /**
   * Creates the commands.
   *
   * @param listInstructionsQuery lists the rules files for {@code /init status}
   * @param turnExecutor runs the turn that writes the project rules
   * @param mapper builds queries from the CLI state
   * @param properties harness settings with the global rules file
   * @param terminal terminal to print to
   */
  public ProjectSlashCommands(ListInstructionsQuery listInstructionsQuery,
      TurnExecutor turnExecutor, ReplCliMapper mapper, HarnessProperties properties,
      Terminal terminal) {
    this.listInstructionsQuery = listInstructionsQuery;
    this.turnExecutor = turnExecutor;
    this.mapper = mapper;
    this.globalFile = properties.globalInstructionsFile().toAbsolutePath().normalize();
    this.terminal = terminal;
  }

  /**
   * {@code /init}: lets the model write {@code INIT.md} of the project; {@code /init status}
   * shows the rules files the next turn uses; {@code /init --global} tells where the rules of
   * every session are.
   *
   * @param session CLI state
   * @param argument empty, {@code status} or {@code --global}
   */
  public void init(SessionState session, String argument) {
    if (argument.isBlank()) {
      turnExecutor.init(session).ifPresent(this::printOutcome);
    } else if (STATUS.equalsIgnoreCase(argument)) {
      printStatus(session);
    } else if (GLOBAL.equals(argument)) {
      printGlobal(session);
    } else {
      println("Формат: " + INIT_USAGE);
    }
  }

  private void printOutcome(InitProjectResult result) {
    switch (result.outcome()) {
      case AGENT_TURN -> println("Правила проекта: " + result.file()
          + ". Они действуют со следующего хода, /init status покажет их");
      case TEMPLATE_CREATED -> println("Модель не умеет вызывать инструменты, поэтому создан "
          + "шаблон " + result.file() + ". Заполните разделы: правила действуют со следующего "
          + "хода");
      case FILE_KEPT -> println("Модель не умеет вызывать инструменты, а " + result.file()
          + " уже есть: файл не изменён. Дополните его вручную или выберите модель с "
          + "инструментами (/model)");
    }
  }

  private void printStatus(SessionState session) {
    List<InstructionFileResult> files = listInstructions(session);
    PrintWriter writer = terminal.writer();
    if (files.isEmpty()) {
      writer.println("Правил нет: создайте ~/.harness/INIT.md для всех сессий или INIT.md в "
          + "папке проекта (/init)");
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

  private void printGlobal(SessionState session) {
    Optional<InstructionFileResult> global = listInstructions(session).stream()
        .filter(file -> file.scope() == InstructionScope.GLOBAL)
        .findFirst();
    println("Общие правила для всех сессий и чатов: " + globalFile
        + global.map(file -> "  " + file.chars() + " симв.")
            .orElse("  (файла нет или он пуст: создайте его в редакторе)"));
  }

  private List<InstructionFileResult> listInstructions(SessionState session) {
    return listInstructionsQuery.execute(mapper.toListInstructionsCriteria(session));
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
