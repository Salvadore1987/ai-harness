package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;
import java.util.Locale;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.SkillSummaryResult;
import dev.localllm.harness.application.model.SkillSource;
import dev.localllm.harness.application.port.in.ListSkillsQuery;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash commands of the skills: {@code /skills}, {@code /skill <name> [arguments]} and
 * {@code /<name> [arguments]} for a skill whose name is not a built-in command.
 */
@Component
public class SkillSlashCommands {

  /** Usage of {@code /skill}. */
  static final String SKILL_USAGE = "/skill <имя> [аргументы]";

  private final ListSkillsQuery listSkillsQuery;
  private final TurnExecutor turnExecutor;
  private final ReplCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the commands.
   *
   * @param listSkillsQuery lists the skills of the session
   * @param turnExecutor runs the turn of a skill call
   * @param mapper builds queries from the CLI state
   * @param terminal terminal to print to
   */
  public SkillSlashCommands(ListSkillsQuery listSkillsQuery, TurnExecutor turnExecutor,
      ReplCliMapper mapper, Terminal terminal) {
    this.listSkillsQuery = listSkillsQuery;
    this.turnExecutor = turnExecutor;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  /**
   * {@code /skills}: lists the skills the session sees with their source.
   *
   * @param session CLI state
   */
  public void skills(SessionState session) {
    List<SkillSummaryResult> skills = list(session);
    if (skills.isEmpty()) {
      println("Skills нет. Skill — папка с SKILL.md в ~/.harness/skills/ (общие) или в "
          + ".harness/skills/ проекта");
      return;
    }
    TextTable table = new TextTable(List.of(TextTable.Column.left("SKILL"),
        TextTable.Column.left("ИСТОЧНИК"), TextTable.Column.left("ОПИСАНИЕ")));
    for (SkillSummaryResult skill : skills) {
      table.addRow(skill.name(), skill.source() == SkillSource.GLOBAL ? "общий" : "проект",
          shorten(skill.description()));
    }
    table.lines().forEach(terminal.writer()::println);
    println("Вызов: /<имя> [аргументы] или " + SKILL_USAGE);
  }

  /**
   * {@code /skill <name> [arguments]}: calls a skill, also one named like a built-in command.
   *
   * @param session CLI state
   * @param argument skill name and arguments
   */
  public void skill(SessionState session, String argument) {
    String[] parts = argument.strip().split("\\s+", 2);
    if (parts[0].isEmpty()) {
      println("Использование: " + SKILL_USAGE + ". Список: /skills");
      return;
    }
    turnExecutor.executeSkill(session, parts[0], parts.length > 1 ? parts[1] : "");
  }

  /**
   * Calls a skill typed as {@code /<name>}, if the session sees one with this name.
   *
   * @param session CLI state
   * @param command the command as typed, with the slash
   * @param arguments the rest of the input
   * @return whether there was such a skill
   */
  public boolean call(SessionState session, String command, String arguments) {
    String name = command.substring(1).toLowerCase(Locale.ROOT);
    if (list(session).stream().noneMatch(skill -> skill.name().equals(name))) {
      return false;
    }
    turnExecutor.executeSkill(session, name, arguments);
    return true;
  }

  /**
   * Names of the skills for completion.
   *
   * @param session CLI state
   * @return {@code /<name>} of every skill
   */
  public List<String> completions(SessionState session) {
    return list(session).stream().map(skill -> "/" + skill.name()).toList();
  }

  private List<SkillSummaryResult> list(SessionState session) {
    return listSkillsQuery.execute(mapper.toListSkillsCriteria(session));
  }

  private static String shorten(String description) {
    String line = description.replace('\n', ' ');
    return line.length() > 80 ? line.substring(0, 79) + "…" : line;
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
