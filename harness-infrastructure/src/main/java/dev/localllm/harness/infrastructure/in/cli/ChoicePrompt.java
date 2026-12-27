package dev.localllm.harness.infrastructure.in.cli;

import java.io.IOError;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import org.jline.keymap.BindingReader;
import org.jline.keymap.KeyMap;
import org.jline.reader.EndOfFileException;
import org.jline.terminal.Attributes;
import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;
import org.jline.utils.InfoCmp.Capability;
import org.jspecify.annotations.Nullable;

/**
 * A list to pick an item from: arrows or a digit select, Enter confirms. The list is erased after
 * the answer.
 */
final class ChoicePrompt {

  private static final int DEFAULT_WIDTH = 80;
  private static final int MAX_DIGIT = 9;
  private static final char CTRL_C = 3;
  private static final long TYPED_BEFORE_MILLIS = 20;
  /** How long a lone Esc waits for the rest of an escape sequence (ADR-018). */
  private static final long ESCAPE_MILLIS = 100;
  /** The amber of the harness, see docs/cli-design-plan.md. */
  private static final AttributedStyle MARK_STYLE = AttributedStyle.DEFAULT.foreground(215);
  private static final AttributedStyle SELECTED_STYLE = AttributedStyle.DEFAULT.bold();
  private static final AttributedStyle HINT_STYLE = AttributedStyle.DEFAULT.faint();

  private final Terminal terminal;
  private final List<String> choices;
  private final String hint;
  private List<AttributedString> drawn = List.of();

  /**
   * Creates the list.
   *
   * @param terminal terminal to draw on
   * @param choices the items
   * @param escape what Esc does, for the hint
   */
  ChoicePrompt(Terminal terminal, List<String> choices, String escape) {
    this.terminal = terminal;
    this.choices = List.copyOf(choices);
    this.hint = "  ↑↓ или 1–" + Math.min(MAX_DIGIT, choices.size())
        + " выбрать · Enter подтвердить · Esc " + escape + " · Ctrl+C остановить ход";
  }

  /**
   * Shows the list and waits for the answer.
   *
   * @return index of the item; empty after Esc or if the input ended
   * @throws InputCancelledException if the person pressed Ctrl+C
   */
  OptionalInt choose() {
    Attributes before = terminal.enterRawMode();
    try {
      // Ctrl+C is read as a key: a signal would not end the wait for one.
      Attributes raw = terminal.getAttributes();
      raw.setLocalFlag(Attributes.LocalFlag.ISIG, false);
      terminal.setAttributes(raw);
      dropTypedBefore();
      return read();
    } finally {
      erase();
      terminal.writer().flush();
      terminal.setAttributes(before);
    }
  }

  /**
   * Replaces the characters that could hide a part of a text of the model: escape sequences,
   * carriage returns, changes of the writing direction.
   *
   * @param text one line of text
   * @return the text as it is safe to print
   */
  static String visible(String text) {
    return text.replace("\t", "  ").replaceAll("[\\p{Cc}\\p{Cf}]", "�");
  }

  /** What was typed earlier cannot confirm what the person had not seen. */
  private void dropTypedBefore() {
    try {
      int key = terminal.reader().read(TYPED_BEFORE_MILLIS);
      while (key >= 0) {
        if (key == CTRL_C) {
          throw new InputCancelledException();
        }
        key = terminal.reader().read(TYPED_BEFORE_MILLIS);
      }
    } catch (IOException e) {
      throw new IOError(e);
    }
  }

  private OptionalInt read() {
    BindingReader keys = new BindingReader(terminal.reader());
    KeyMap<Key> keyMap = keyMap();
    int selected = 0;
    while (true) {
      draw(selected);
      Key key = next(keys, keyMap);
      if (key == null) {
        return OptionalInt.empty();
      }
      switch (key) {
        case ENTER -> {
          return OptionalInt.of(selected);
        }
        case ESCAPE -> {
          return OptionalInt.empty();
        }
        case CANCEL -> throw new InputCancelledException();
        case OTHER_CSI -> skipSequence(keys);
        case OTHER_SS3 -> keys.readCharacter();
        default -> selected = move(key, selected, keys.getLastBinding());
      }
    }
  }

  private int move(Key key, int selected, String typed) {
    return switch (key) {
      case UP -> Math.floorMod(selected - 1, choices.size());
      case DOWN -> (selected + 1) % choices.size();
      case DIGIT -> Integer.parseInt(typed) - 1;
      default -> selected;
    };
  }

  private static @Nullable Key next(BindingReader keys, KeyMap<Key> keyMap) {
    try {
      return keys.readBinding(keyMap);
    } catch (EndOfFileException e) {
      return null;
    }
  }

  private KeyMap<Key> keyMap() {
    KeyMap<Key> keyMap = new KeyMap<>();
    keyMap.setAmbiguousTimeout(ESCAPE_MILLIS);
    keyMap.bind(Key.UP, "\033[A", "\033OA");
    keyMap.bind(Key.DOWN, "\033[B", "\033OB");
    keyMap.bind(Key.ENTER, "\r", "\n");
    keyMap.bind(Key.ESCAPE, "\033");
    keyMap.bind(Key.CANCEL, String.valueOf(CTRL_C));
    // Without these any other special key, such as Delete, would count as Esc.
    keyMap.bind(Key.OTHER_CSI, "\033[");
    keyMap.bind(Key.OTHER_SS3, "\033O");
    for (int digit = 1; digit <= Math.min(MAX_DIGIT, choices.size()); digit++) {
      keyMap.bind(Key.DIGIT, String.valueOf(digit));
    }
    return keyMap;
  }

  /** Reads the rest of a control sequence, up to its final byte. */
  private static void skipSequence(BindingReader keys) {
    int key = keys.readCharacter();
    while (key >= ' ' && key < '@') {
      key = keys.readCharacter();
    }
  }

  private void draw(int selected) {
    erase();
    List<AttributedString> lines = new ArrayList<>();
    for (int i = 0; i < choices.size(); i++) {
      String label = (i + 1) + "  " + visible(choices.get(i));
      lines.add(fit(new AttributedStringBuilder()
          .append(i == selected ? "  › " : "    ", MARK_STYLE)
          .append(label, i == selected ? SELECTED_STYLE : AttributedStyle.DEFAULT)
          .toAttributedString()));
    }
    lines.add(fit(new AttributedString(hint, HINT_STYLE)));
    lines.forEach(line -> terminal.writer().println(line.toAnsi(terminal)));
    terminal.writer().flush();
    drawn = lines;
  }

  private void erase() {
    if (drawn.isEmpty()) {
      return;
    }
    // A window made narrower since then has wrapped the lines.
    int rows = drawn.stream()
        .mapToInt(line -> Math.max(1, Math.ceilDiv(line.columnLength(), width()))).sum();
    terminal.writer().print('\r');
    for (int i = 0; i < rows; i++) {
      terminal.puts(Capability.cursor_up);
    }
    terminal.puts(Capability.clr_eos);
    drawn = List.of();
  }

  private AttributedString fit(AttributedString line) {
    // The last column stays free: some terminals wrap as soon as it is filled.
    int columns = Math.max(2, width() - 1);
    return line.columnLength() <= columns ? line : new AttributedStringBuilder()
        .append(line.columnSubSequence(0, columns - 1)).append("…").toAttributedString();
  }

  private int width() {
    return terminal.getWidth() > 0 ? terminal.getWidth() : DEFAULT_WIDTH;
  }

  private enum Key { UP, DOWN, DIGIT, ENTER, ESCAPE, CANCEL, OTHER_CSI, OTHER_SS3 }
}
