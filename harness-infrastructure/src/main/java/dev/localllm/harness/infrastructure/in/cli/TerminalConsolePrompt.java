package dev.localllm.harness.infrastructure.in.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;

import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.UserInterruptException;
import org.jline.reader.impl.LineReaderImpl;
import org.jline.terminal.Terminal;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Asks through the JLine terminal; a secret is read with no echo at all, not even masked.
 */
@Component
public class TerminalConsolePrompt implements ConsolePrompt {

  private final Terminal terminal;

  /**
   * Creates the prompt.
   *
   * @param terminal terminal of the harness
   */
  public TerminalConsolePrompt(Terminal terminal) {
    this.terminal = terminal;
  }

  @Override
  public boolean interactive() {
    String type = terminal.getType();
    return !Terminal.TYPE_DUMB.equals(type) && !Terminal.TYPE_DUMB_COLOR.equals(type);
  }

  @Override
  public String ask(String prompt) {
    return read(prompt, null);
  }

  @Override
  public OptionalInt choose(List<String> choices, String escape) {
    return new ChoicePrompt(terminal, choices, escape).choose();
  }

  @Override
  public String askSecret(String prompt) {
    return read(prompt, LineReaderImpl.NULL_MASK);
  }

  @Override
  public String readStandardInput() {
    try {
      BufferedReader reader =
          new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
      return Objects.requireNonNullElse(reader.readLine(), "").strip();
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read the standard input", e);
    }
  }

  private String read(String prompt, @Nullable Character mask) {
    LineReader reader = LineReaderBuilder.builder()
        .terminal(terminal)
        // An answer is text, "!" in it does not recall the history.
        .option(LineReader.Option.DISABLE_EVENT_EXPANSION, true)
        .build();
    try {
      return reader.readLine(prompt, mask).strip();
    } catch (EndOfFileException e) {
      return "";
    } catch (UserInterruptException e) {
      throw new InputCancelledException(e);
    }
  }
}
