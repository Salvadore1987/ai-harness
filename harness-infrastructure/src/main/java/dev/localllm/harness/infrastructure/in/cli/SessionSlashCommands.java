package dev.localllm.harness.infrastructure.in.cli;

import java.io.PrintWriter;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

import org.jline.terminal.Terminal;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.CompactionResult;
import dev.localllm.harness.application.dto.result.ContextUsageResult;
import dev.localllm.harness.application.dto.result.EngineUsageResult;
import dev.localllm.harness.application.dto.result.ExportedSessionResult;
import dev.localllm.harness.application.dto.result.PurgedSessionsResult;
import dev.localllm.harness.application.dto.result.SavedAnswerResult;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.port.in.CompactSessionUseCase;
import dev.localllm.harness.application.port.in.ExportSessionUseCase;
import dev.localllm.harness.application.port.in.GetContextUsageQuery;
import dev.localllm.harness.application.port.in.ListSessionsQuery;
import dev.localllm.harness.application.port.in.PurgeSessionsUseCase;
import dev.localllm.harness.application.port.in.ResumeSessionUseCase;
import dev.localllm.harness.application.port.in.SaveAnswerUseCase;
import dev.localllm.harness.application.port.in.StartSessionUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Slash commands about the session: {@code /clear /sessions /purge /resume /compact
 * /context /save /export}.
 */
@Component
public class SessionSlashCommands {

  /** Length of the identifier prefix shown by {@code /sessions}; unique per millisecond. */
  static final int SHORT_ID_LENGTH = 13;

  /** Usage of {@code /export}, shown in the help and on a wrong flag. */
  static final String EXPORT_USAGE =
      "/export [файл] [--thinking] [--no-tools] [--memory] [--agents]";

  private static final String THINKING_FLAG = "--thinking";
  private static final String NO_TOOLS_FLAG = "--no-tools";
  private static final String MEMORY_FLAG = "--memory";
  private static final String AGENTS_FLAG = "--agents";
  private static final DateTimeFormatter CREATED_AT =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT).withZone(ZoneId.systemDefault());

  private final StartSessionUseCase startSessionUseCase;
  private final ResumeSessionUseCase resumeSessionUseCase;
  private final ListSessionsQuery listSessionsQuery;
  private final PurgeSessionsUseCase purgeSessionsUseCase;
  private final CompactSessionUseCase compactSessionUseCase;
  private final GetContextUsageQuery getContextUsageQuery;
  private final SaveAnswerUseCase saveAnswerUseCase;
  private final ExportSessionUseCase exportSessionUseCase;
  private final ReplCliMapper mapper;
  private final Terminal terminal;

  /**
   * Creates the commands.
   *
   * @param startSessionUseCase starts a new session for {@code /clear}
   * @param resumeSessionUseCase finds the session for {@code /resume}
   * @param listSessionsQuery lists sessions for {@code /sessions}
   * @param purgeSessionsUseCase deletes sessions for {@code /purge}
   * @param compactSessionUseCase compacts the history for {@code /compact}
   * @param getContextUsageQuery measures the context for {@code /context}
   * @param saveAnswerUseCase saves the latest answer for {@code /save}
   * @param exportSessionUseCase exports the session for {@code /export}
   * @param mapper builds commands from the CLI state
   * @param terminal terminal to print to
   */
  public SessionSlashCommands(
      StartSessionUseCase startSessionUseCase,
      ResumeSessionUseCase resumeSessionUseCase,
      ListSessionsQuery listSessionsQuery,
      PurgeSessionsUseCase purgeSessionsUseCase,
      CompactSessionUseCase compactSessionUseCase,
      GetContextUsageQuery getContextUsageQuery,
      SaveAnswerUseCase saveAnswerUseCase,
      ExportSessionUseCase exportSessionUseCase,
      ReplCliMapper mapper,
      Terminal terminal) {
    this.startSessionUseCase = startSessionUseCase;
    this.resumeSessionUseCase = resumeSessionUseCase;
    this.listSessionsQuery = listSessionsQuery;
    this.purgeSessionsUseCase = purgeSessionsUseCase;
    this.compactSessionUseCase = compactSessionUseCase;
    this.getContextUsageQuery = getContextUsageQuery;
    this.saveAnswerUseCase = saveAnswerUseCase;
    this.exportSessionUseCase = exportSessionUseCase;
    this.mapper = mapper;
    this.terminal = terminal;
  }

  /**
   * {@code /clear}: starts a new session; the current one stays stored.
   *
   * @param session CLI state
   */
  public void clear(SessionState session) {
    session.startNew(
        startSessionUseCase.execute(mapper.toStartSessionCommand(session)).sessionId());
    println("Новая сессия. Предыдущую можно продолжить через /resume");
  }

  /**
   * {@code /sessions}: lists the stored sessions of the working directory.
   *
   * @param session CLI state
   */
  public void sessions(SessionState session) {
    List<SessionSummaryResult> sessions =
        listSessionsQuery.execute(mapper.toListSessionsCriteria(session));
    if (sessions.isEmpty()) {
      println("В этой директории нет сохранённых сессий");
      return;
    }
    PrintWriter writer = terminal.writer();
    for (SessionSummaryResult stored : sessions) {
      String id = stored.sessionId().toString().substring(0, SHORT_ID_LENGTH);
      String marker = stored.sessionId().equals(session.getSessionId()) ? "* " : "  ";
      writer.printf(Locale.ROOT, "%s%s  %s  %3d сообщ.  %s%n", marker, id,
          CREATED_AT.format(stored.createdAt()), stored.messageCount(), stored.title());
    }
    writer.println("Продолжить: /resume <id>");
    writer.flush();
  }

  /**
   * {@code /purge}: deletes the stored sessions of the working directory except the current one.
   *
   * @param session CLI state
   */
  public void purge(SessionState session) {
    PurgedSessionsResult result =
        purgeSessionsUseCase.execute(mapper.toPurgeSessionsCommand(session));
    println(result.deletedCount() == 0
        ? "Удалять нечего: других сессий в этой директории нет"
        : "Удалено сессий: " + result.deletedCount() + ". Текущая сессия сохранена");
  }

  /**
   * {@code /resume [id]}: switches to a stored session, the latest one without an argument,
   * with its provider and model, in the default mode. The model is validated afterwards by
   * {@link ModelSlashCommands#applySessionModel}.
   *
   * @param session CLI state
   * @param reference identifier or prefix, empty for the latest session
   */
  public void resume(SessionState session, String reference) {
    SessionSummaryResult resumed =
        resumeSessionUseCase.execute(mapper.toResumeSessionCommand(session, reference));
    session.resume(resumed);
    session.applyModelName(resumed.model());
    session.setMode(session.defaultMode());
    println("Сессия «" + resumed.title() + "» (" + resumed.messageCount() + " сообщ.)");
  }

  /**
   * {@code /compact}: compacts the history of the current session.
   *
   * @param session CLI state
   */
  public void compact(SessionState session) {
    CompactionResult result =
        compactSessionUseCase.execute(mapper.toCompactSessionCommand(session));
    if (!result.compacted()) {
      println("Сжимать нечего: история ещё короткая");
      return;
    }
    println(String.format(Locale.ROOT, "История сжата%s: ~%d → ~%d токенов",
        result.summarized() ? "" : " без сводки (модель не ответила)",
        result.tokensBefore(), result.tokensAfter()));
  }

  /**
   * {@code /context}: shows how full the context window is.
   *
   * @param session CLI state
   */
  public void context(SessionState session) {
    ContextUsageResult usage =
        getContextUsageQuery.execute(mapper.toContextUsageCriteria(session));
    EngineUsageResult engine = usage.engine();
    if (engine != null) {
      println(String.format(Locale.ROOT, "Контекст: %d из %d токенов (%d %%), по данным "
          + "Claude Code после последнего хода, модель %s", usage.usedTokens(),
          usage.budgetTokens(), usage.percent(), engine.model()));
      println(String.format(Locale.ROOT, "  стоимость с запуска harness: $%.4f",
          engine.totalCostUsd()));
      return;
    }
    println(String.format(Locale.ROOT, "Контекст: ~%d из %d токенов (%d %%)",
        usage.usedTokens(), usage.budgetTokens(), usage.percent()));
    println("  " + usage.sections().stream()
        .filter(section -> section.tokens() > 0 || section.kind() == PromptSectionKind.HISTORY)
        .map(section -> sectionName(section.kind()) + " ~" + section.tokens())
        .collect(Collectors.joining(" · ")));
  }

  /**
   * {@code /save [file]}: writes the latest answer to a file as it is stored, without asking the
   * model again.
   *
   * @param session CLI state
   * @param path target file, empty for {@code answer-<date>-<time>.md}
   */
  public void save(SessionState session, String path) {
    SavedAnswerResult result =
        saveAnswerUseCase.execute(mapper.toSaveAnswerCommand(session, path));
    println(String.format(Locale.ROOT, "Ответ сохранён в %s (%d симв.)",
        result.file(), result.characters()));
  }

  /**
   * {@code /export [file] [--thinking] [--no-tools] [--memory] [--agents]}: writes the whole
   * session to a Markdown file, including the messages a compaction replaced; {@code --memory}
   * adds the memory the session sees, {@code --agents} the work of the agents it called.
   *
   * @param session CLI state
   * @param argument target file and flags; without a file {@code session-<date>-<time>.md}
   */
  public void export(SessionState session, String argument) {
    List<String> words = new ArrayList<>(Arrays.stream(argument.split("\\s+"))
        .filter(word -> !word.isEmpty())
        .toList());
    boolean includeThinking = words.remove(THINKING_FLAG);
    boolean includeTools = !words.remove(NO_TOOLS_FLAG);
    boolean includeMemory = words.remove(MEMORY_FLAG);
    boolean includeAgents = words.remove(AGENTS_FLAG);
    Optional<String> unknownFlag = words.stream().filter(word -> word.startsWith("--")).findFirst();
    if (unknownFlag.isPresent()) {
      println("Неизвестный флаг " + unknownFlag.get() + ". Формат: " + EXPORT_USAGE);
      return;
    }
    ExportedSessionResult result = exportSessionUseCase.execute(mapper.toExportSessionCommand(
        session, String.join(" ", words), includeThinking, includeTools, includeMemory,
        includeAgents));
    println(String.format(Locale.ROOT, "Сессия экспортирована в %s (%d симв.)",
        result.file(), result.markdown().length()));
  }

  private static String sectionName(PromptSectionKind kind) {
    return switch (kind) {
      case BASE -> "системный промпт";
      case AGENT -> "роль агента";
      case AGENT_SKILLS -> "skills агента";
      case INSTRUCTIONS -> "правила INIT.md";
      case SKILLS -> "skills";
      case MEMORY -> "память";
      case KNOWLEDGE -> "база знаний";
      case HISTORY -> "история";
    };
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
