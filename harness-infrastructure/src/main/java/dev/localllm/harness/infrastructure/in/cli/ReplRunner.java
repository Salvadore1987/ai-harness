package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;

import org.jline.keymap.KeyMap;
import org.jline.reader.Binding;
import org.jline.reader.Completer;
import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.Reference;
import org.jline.reader.UserInterruptException;
import org.jline.reader.impl.completer.AggregateCompleter;
import org.jline.reader.impl.DefaultParser;
import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStyle;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * Interactive read-eval-print loop on JLine.
 *
 * <p>Ctrl+C on an empty prompt arms the exit, a second consecutive Ctrl+C leaves; Ctrl+D leaves
 * immediately. A trailing backslash or Alt+Enter continues the input on the next line.
 */
@Component
public class ReplRunner {

  private static final String PROMPT = "› ";
  private static final String INSERT_NEWLINE_WIDGET = "harness-insert-newline";
  private static final AttributedStyle HINT_STYLE = AttributedStyle.DEFAULT.faint();

  private final Terminal terminal;
  private final TurnExecutor turnExecutor;
  private final SlashCommandDispatcher dispatcher;
  private final SessionStatus sessionStatus;
  private final Path historyFile;

  /**
   * Creates the REPL.
   *
   * @param terminal terminal to read from and print to
   * @param turnExecutor runs chat turns
   * @param dispatcher executes slash commands
   * @param sessionStatus builds the status line under the input
   * @param properties harness settings with the home directory for the input history
   */
  public ReplRunner(
      Terminal terminal,
      TurnExecutor turnExecutor,
      SlashCommandDispatcher dispatcher,
      SessionStatus sessionStatus,
      HarnessProperties properties) {
    this.terminal = terminal;
    this.turnExecutor = turnExecutor;
    this.dispatcher = dispatcher;
    this.sessionStatus = sessionStatus;
    this.historyFile = properties.home().resolve("history");
  }

  /**
   * Reads and executes input until the user leaves.
   *
   * @param session CLI state
   */
  public void run(SessionState session) {
    StatusLineReader reader = createReader(session);
    printBanner(session);
    for (String input = readInput(reader, session); input != null;
        input = readInput(reader, session)) {
      if (handle(input, session) == SlashOutcome.EXIT) {
        return;
      }
    }
  }

  private @Nullable String readInput(StatusLineReader reader, SessionState session) {
    // Any turn or command may have changed the context, its size or the model.
    sessionStatus.refresh(session, reader::refresh);
    boolean exitArmed = false;
    while (true) {
      try {
        return normalize(
            reader.readLine(session.getMode() == SessionMode.CHAT
                ? PROMPT : session.getMode().label() + PROMPT));
      } catch (UserInterruptException e) {
        boolean emptyPrompt = e.getPartialLine().isEmpty();
        if (emptyPrompt && exitArmed) {
          return null;
        }
        exitArmed = emptyPrompt;
        if (exitArmed) {
          hint("Нажмите Ctrl+C ещё раз для выхода");
        }
      } catch (EndOfFileException e) {
        return null;
      }
    }
  }

  static String normalize(String line) {
    return line.replace("\\\n", "\n").strip();
  }

  private SlashOutcome handle(String input, SessionState session) {
    if (input.startsWith("/")) {
      return dispatcher.dispatch(input, session);
    }
    if (!input.isEmpty()) {
      turnExecutor.execute(session, input);
    }
    return SlashOutcome.CONTINUE;
  }

  private StatusLineReader createReader(SessionState session) {
    DefaultParser parser = new DefaultParser();
    parser.setEofOnEscapedNewLine(true);
    parser.setEofOnUnclosedQuote(false);
    parser.setQuoteChars(new char[0]);
    StatusLineReader reader =
        new StatusLineReader(terminal, "harness", () -> sessionStatus.line(session));
    reader.setParser(parser);
    reader.setCompleter(completer(session));
    reader.setVariable(LineReader.HISTORY_FILE, historyFile);
    reader.setVariable(LineReader.SECONDARY_PROMPT_PATTERN, "  ");
    reader.option(LineReader.Option.DISABLE_EVENT_EXPANSION, true);
    reader.getWidgets().put(INSERT_NEWLINE_WIDGET, () -> {
      reader.getBuffer().write('\n');
      return true;
    });
    KeyMap<Binding> mainKeyMap = reader.getKeyMaps().get(LineReader.MAIN);
    if (mainKeyMap != null) {
      mainKeyMap.bind(new Reference(INSERT_NEWLINE_WIDGET), KeyMap.alt('\r'));
    }
    return reader;
  }

  private Completer completer(SessionState session) {
    return new AggregateCompleter(
        new SlashCommandCompleter(() -> dispatcher.completions(session)),
        new SlashArgumentCompleter(command -> dispatcher.argumentCompletions(session, command)),
        new FileMentionCompleter(session.getWorkingDirectory()));
  }

  private void printBanner(SessionState session) {
    String title = session.getTitle();
    hint("harness · " + session.getProvider().value()
        + " · модель " + session.getModel()
        + " · режим " + session.getMode().label()
        + " · размышления " + (session.isThinkingEnabled() ? "on" : "off")
        + " · " + session.getWorkingDirectory()
        + " · /help — команды");
    if (title != null) {
      hint("продолжаю сессию «" + title + "»");
    }
  }

  private void hint(String text) {
    terminal.writer().println(new AttributedString(text, HINT_STYLE).toAnsi(terminal));
    terminal.writer().flush();
  }
}
