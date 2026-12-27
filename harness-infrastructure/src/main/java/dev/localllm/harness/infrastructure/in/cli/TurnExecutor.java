package dev.localllm.harness.infrastructure.in.cli;

import java.util.Locale;
import java.util.Optional;
import java.util.function.Supplier;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStyle;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.InitProjectResult;
import dev.localllm.harness.application.dto.result.TurnResult;
import dev.localllm.harness.application.port.in.CancelTurnUseCase;
import dev.localllm.harness.application.port.in.ExpandSkillQuery;
import dev.localllm.harness.application.port.in.InitProjectUseCase;
import dev.localllm.harness.application.port.in.RunAgentTurnUseCase;
import dev.localllm.harness.application.port.in.SendMessageUseCase;
import dev.localllm.harness.infrastructure.config.DisplayOptions;
import dev.localllm.harness.infrastructure.in.cli.handlers.CliErrorReporter;
import dev.localllm.harness.infrastructure.in.cli.mapper.ReplCliMapper;
import dev.localllm.harness.infrastructure.in.shared.FileMentionExpander;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;
import dev.localllm.harness.infrastructure.out.console.ConsoleTurnOutputAdapter;

/**
 * Runs one turn from the CLI as a chat or an agent turn, depending on the mode: Ctrl+C cancels
 * the generation, failures are reported.
 */
@Component
public class TurnExecutor {

  private static final AttributedStyle STATS_STYLE = AttributedStyle.DEFAULT.faint();
  private static final AttributedStyle WARNING_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.YELLOW);

  private final SendMessageUseCase sendMessageUseCase;
  private final RunAgentTurnUseCase runAgentTurnUseCase;
  private final InitProjectUseCase initProjectUseCase;
  private final ExpandSkillQuery expandSkillQuery;
  private final CancelTurnUseCase cancelTurnUseCase;
  private final CliApprovalAdapter approvals;
  private final ConsoleTurnOutputAdapter output;
  private final SessionStatus sessionStatus;
  private final ReplCliMapper mapper;
  private final FileMentionExpander fileMentionExpander;
  private final CliErrorReporter errorReporter;
  private final DisplayOptions displayOptions;
  private final Terminal terminal;

  /**
   * Creates the executor.
   *
   * @param sendMessageUseCase runs a chat turn
   * @param runAgentTurnUseCase runs an agent turn
   * @param initProjectUseCase writes the project rules in an agent turn
   * @param expandSkillQuery builds the message of a skill call
   * @param cancelTurnUseCase cancels the running turn on Ctrl+C
   * @param approvals tells the mode the user chose during the turn
   * @param output shows what goes on while the turn runs
   * @param sessionStatus builds the status line
   * @param mapper builds commands from the CLI state
   * @param fileMentionExpander attaches files mentioned as {@code @path}
   * @param errorReporter prints failures
   * @param displayOptions tells whether turn statistics are printed
   * @param terminal terminal receiving the interrupt signal
   */
  public TurnExecutor(
      SendMessageUseCase sendMessageUseCase,
      RunAgentTurnUseCase runAgentTurnUseCase,
      InitProjectUseCase initProjectUseCase,
      ExpandSkillQuery expandSkillQuery,
      CancelTurnUseCase cancelTurnUseCase,
      CliApprovalAdapter approvals,
      ConsoleTurnOutputAdapter output,
      SessionStatus sessionStatus,
      ReplCliMapper mapper,
      FileMentionExpander fileMentionExpander,
      CliErrorReporter errorReporter,
      DisplayOptions displayOptions,
      Terminal terminal) {
    this.sendMessageUseCase = sendMessageUseCase;
    this.runAgentTurnUseCase = runAgentTurnUseCase;
    this.initProjectUseCase = initProjectUseCase;
    this.expandSkillQuery = expandSkillQuery;
    this.cancelTurnUseCase = cancelTurnUseCase;
    this.approvals = approvals;
    this.output = output;
    this.sessionStatus = sessionStatus;
    this.mapper = mapper;
    this.fileMentionExpander = fileMentionExpander;
    this.errorReporter = errorReporter;
    this.displayOptions = displayOptions;
    this.terminal = terminal;
  }

  /**
   * Attaches mentioned files, sends the message and waits for the answer.
   *
   * @param session CLI state
   * @param text user message
   * @return the finished turn, or empty if it failed (the failure is already reported)
   */
  public Optional<TurnResult> execute(SessionState session, String text) {
    return interruptible(session, () -> run(session, attach(session, text), text));
  }

  /**
   * Calls a skill: attaches the files mentioned in the arguments, puts the instructions of the
   * skill after them and sends the message.
   *
   * @param session CLI state
   * @param name skill name
   * @param arguments the rest of the input, may be empty
   * @return the finished turn, or empty if it failed (the failure is already reported)
   */
  public Optional<TurnResult> executeSkill(SessionState session, String name, String arguments) {
    return interruptible(session, () -> run(session, expandSkillQuery.execute(
        mapper.toExpandSkillCriteria(session, name, attach(session, arguments))).text(),
        arguments));
  }

  private String attach(SessionState session, String text) {
    FileMentionExpander.Expansion expansion =
        fileMentionExpander.expand(text, session.getWorkingDirectory());
    expansion.problems().forEach(problem -> printStyled("⚠ " + problem, WARNING_STYLE));
    return expansion.text();
  }

  private TurnResult run(SessionState session, String text, String userText) {
    TurnResult result = live(session, () -> session.getMode() == SessionMode.CHAT
        ? sendMessageUseCase.execute(mapper.toSendMessageCommand(session, text, userText))
        : runAgentTurnUseCase.execute(
            mapper.toRunAgentTurnCommand(session, text, userText)));
    printStatsIfVerbose(result);
    return result;
  }

  /**
   * Lets the model write the project rules in an agent turn with the permissions of the session
   * mode; a plan session asks before it writes the file.
   *
   * @param session CLI state
   * @return what was done, or empty if it failed (the failure is already reported)
   */
  public Optional<InitProjectResult> init(SessionState session) {
    return interruptible(session, () -> {
      InitProjectResult result =
          live(session, () -> initProjectUseCase.execute(mapper.toInitProjectCommand(session)));
      TurnResult turn = result.turn();
      if (turn != null) {
        printStatsIfVerbose(turn);
      }
      return result;
    });
  }

  /** Nothing but the output of the turn may print meanwhile. */
  private <T> T live(SessionState session, Supplier<T> turn) {
    output.startTurn(sessionStatus.line(session));
    try {
      return turn.get();
    } finally {
      output.endTurn();
    }
  }

  private <T> Optional<T> interruptible(SessionState session, Supplier<T> action) {
    Terminal.SignalHandler previous = terminal.handle(Terminal.Signal.INT,
        signal -> cancelTurnUseCase.execute(mapper.toCancelTurnCommand(session)));
    try {
      return Optional.of(action.get());
    } catch (RuntimeException e) {
      errorReporter.report(e);
      return Optional.empty();
    } finally {
      terminal.handle(Terminal.Signal.INT, previous);
      // Also after a failed turn: the user has chosen the mode for the session.
      approvals.takeMode().ifPresent(mode -> session.setMode(mapper.toSessionMode(mode)));
    }
  }

  private void printStatsIfVerbose(TurnResult result) {
    if (displayOptions.isVerbose()) {
      printStats(result);
    }
  }

  private void printStats(TurnResult result) {
    double seconds = result.elapsed().toMillis() / 1000.0;
    String stats;
    if (result.completionTokens() == 0) {
      stats = String.format(Locale.ROOT, "· %.1f с · сервер не сообщил число токенов", seconds);
    } else {
      stats = String.format(Locale.ROOT,
          "· промпт %d ток. · ответ %d ток. · %.1f ток/с · %.1f с",
          result.promptTokens(), result.completionTokens(),
          result.completionTokens() / Math.max(seconds, 0.001), seconds);
    }
    printStyled(stats, STATS_STYLE);
  }

  private void printStyled(String text, AttributedStyle style) {
    terminal.writer().println(new AttributedString(text, style).toAnsi(terminal));
    terminal.writer().flush();
  }
}
