package dev.localllm.harness.infrastructure.out.console;

import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;

/** What everything that is drawn on the terminal has in common. */
public final class ConsoleText {

  /** The amber of the harness, see docs/cli-design-plan.md. */
  public static final AttributedStyle MARK_STYLE = AttributedStyle.DEFAULT.foreground(215);
  private static final int DEFAULT_WIDTH = 80;

  private ConsoleText() {
  }

  /**
   * Replaces the characters that could hide a part of a text of the model: escape sequences,
   * carriage returns, changes of the writing direction.
   *
   * @param text one line of text
   * @return the text as it is safe to print
   */
  public static String visible(String text) {
    return text.replace("\t", "  ").replaceAll("[\\p{Cc}\\p{Cf}]", "�");
  }

  /**
   * Cuts a line that is too long.
   *
   * @param line the line
   * @param columns how many columns it may take
   * @return the line, with an ellipsis at the end if it was cut
   */
  public static AttributedString fit(AttributedString line, int columns) {
    int room = Math.max(2, columns);
    return line.columnLength() <= room ? line : new AttributedStringBuilder()
        .append(line.columnSubSequence(0, room - 1)).append("…").toAttributedString();
  }

  /**
   * Width of the terminal.
   *
   * @param terminal the terminal
   * @return its columns; 80 if it does not tell
   */
  public static int width(Terminal terminal) {
    return terminal.getWidth() > 0 ? terminal.getWidth() : DEFAULT_WIDTH;
  }
}
