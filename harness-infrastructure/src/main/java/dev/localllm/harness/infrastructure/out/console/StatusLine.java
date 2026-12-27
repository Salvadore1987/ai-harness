package dev.localllm.harness.infrastructure.out.console;

import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;
import org.jspecify.annotations.Nullable;

/**
 * The line at the bottom of the screen: the mode with its meaning on the left, the model and the
 * used share of its context on the right.
 *
 * @param mode label of the mode, for example {@code accept-edits}
 * @param model name of the model
 * @param contextPercent used share of the context; {@code null} while it is not known
 */
public record StatusLine(String mode, String model, @Nullable Integer contextPercent) {

  private static final AttributedStyle HINT_STYLE = AttributedStyle.DEFAULT.faint();
  private static final int GAP = 2;

  /**
   * The same line after the user has changed the mode.
   *
   * @param newMode label of the mode
   * @return the line
   */
  StatusLine withMode(String newMode) {
    return new StatusLine(newMode, model, contextPercent);
  }

  /**
   * Draws the line; in a narrow window the meaning of the mode is left out first.
   *
   * @param columns how many columns it may take
   * @return the line
   */
  public AttributedString render(int columns) {
    AttributedString right = new AttributedString(ConsoleText.visible(model) + share(), HINT_STYLE);
    AttributedString left = new AttributedStringBuilder().append("● ", markStyle()).append(mode)
        .toAttributedString();
    AttributedString full = new AttributedStringBuilder().append(left)
        .append(" " + meaning(), HINT_STYLE).toAttributedString();
    if (full.columnLength() + GAP + right.columnLength() <= columns) {
      left = full;
    }
    int gap = Math.max(GAP, columns - left.columnLength() - right.columnLength());
    return ConsoleText.fit(new AttributedStringBuilder().append(left).append(" ".repeat(gap))
        .append(right).toAttributedString(), columns);
  }

  private String share() {
    if (contextPercent == null) {
      return "";
    }
    return " · контекст " + (contextPercent == 0 ? "<1" : contextPercent) + " %";
  }

  private String meaning() {
    return switch (mode) {
      case "manual" -> "спрашивает перед изменениями";
      case "accept-edits" -> "правит файлы без вопроса";
      case "auto" -> "всё, кроме опасных команд";
      case "plan" -> "только чтение";
      default -> "без инструментов";
    };
  }

  private AttributedStyle markStyle() {
    return switch (mode) {
      case "accept-edits" -> AttributedStyle.DEFAULT.foreground(AttributedStyle.GREEN);
      case "auto" -> AttributedStyle.DEFAULT.foreground(AttributedStyle.RED);
      case "plan" -> AttributedStyle.DEFAULT.foreground(AttributedStyle.BLUE);
      default -> ConsoleText.MARK_STYLE;
    };
  }
}
