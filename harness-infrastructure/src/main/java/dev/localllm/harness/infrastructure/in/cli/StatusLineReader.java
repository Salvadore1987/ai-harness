package dev.localllm.harness.infrastructure.in.cli;

import java.util.HashMap;
import java.util.List;
import java.util.function.Supplier;

import org.jline.reader.LineReader;
import org.jline.reader.impl.LineReaderImpl;
import org.jline.terminal.Size;
import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.InfoCmp.Capability;

import dev.localllm.harness.infrastructure.out.console.ConsoleText;
import dev.localllm.harness.infrastructure.out.console.StatusLine;

/**
 * Line reader with the status line under the input. The reader draws it itself: a second owner
 * of the bottom rows would get in its way (ADR-018).
 */
final class StatusLineReader extends LineReaderImpl {

  private final Supplier<StatusLine> status;
  private boolean finishing;

  /**
   * Creates the reader.
   *
   * @param terminal terminal to read from
   * @param appName name of the application
   * @param status tells what the line shows, asked whenever the input is drawn
   */
  StatusLineReader(Terminal terminal, String appName, Supplier<StatusLine> status) {
    super(terminal, appName, new HashMap<>());
    this.status = status;
  }

  /** Draws the line again if the input is being read; may be called on any thread. */
  void refresh() {
    try {
      callWidget(LineReader.REDISPLAY);
    } catch (IllegalStateException ignored) {
      // Nothing is being read: the next prompt shows the new line.
    }
  }

  @Override
  public AttributedString getDisplayedBufferWithPrompts(List<AttributedString> secondaryPrompts) {
    AttributedString input = super.getDisplayedBufferWithPrompts(secondaryPrompts);
    if (finishing || post != null || terminal.getType().startsWith(Terminal.TYPE_DUMB)) {
      return input;
    }
    return new AttributedStringBuilder().append(input).append("\n")
        .append(status.get().render(ConsoleText.width(terminal) - 1)).toAttributedString();
  }

  /** The line does not stay in the history of the terminal. */
  @Override
  protected void doCleanup(boolean nl) {
    finishing = true;
    try {
      super.doCleanup(nl);
    } finally {
      finishing = false;
    }
  }

  /** The reader draws from the row of the cursor on and would leave the rows above it. */
  @Override
  protected synchronized void handleSignal(Terminal.Signal signal) {
    Size window = terminal.getBufferSize();
    if (signal == Terminal.Signal.WINCH && window.getColumns() > 0
        && (window.getRows() != size.getRows() || window.getColumns() != size.getColumns())) {
      int above = new AttributedStringBuilder().append(prompt).append(buf.upToCursor())
          .toAttributedString().columnSplitLength(window.getColumns()).size() - 1;
      terminal.puts(Capability.carriage_return);
      for (int i = 0; i < above; i++) {
        terminal.puts(Capability.cursor_up);
      }
      terminal.puts(Capability.clr_eos);
    }
    super.handleSignal(signal);
  }
}
