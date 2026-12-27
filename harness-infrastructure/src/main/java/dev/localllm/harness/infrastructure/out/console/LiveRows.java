package dev.localllm.harness.infrastructure.out.console;

import java.time.Duration;
import java.util.List;
import java.util.function.UnaryOperator;

import org.jline.terminal.Attributes;
import org.jline.terminal.Terminal;
import org.jline.utils.AttributedString;
import org.jline.utils.AttributedStringBuilder;
import org.jline.utils.AttributedStyle;
import org.jline.utils.InfoCmp.Capability;
import org.jline.utils.Signals;
import org.jline.utils.Status;
import org.jspecify.annotations.Nullable;

/**
 * The two rows under the output of a running turn: what is going on and for how long, and the
 * {@link StatusLine}. The output scrolls above them (ADR-018). Everything is called and drawn
 * under one lock, that of the output: the rows and the text must not mix.
 */
final class LiveRows {

  private static final Duration FRAME = Duration.ofMillis(100);
  private static final String SPINNER = "⠋⠙⠹⠸⠼⠴⠦⠧⠇⠏";
  private static final int MIN_WINDOW_ROWS = 5;
  private static final String TERM = "TERM";
  private static final int TERMINATED = 143;

  private final Terminal terminal;
  private final Object lock;
  private @Nullable Turn turn;
  private @Nullable Status drawn;
  private @Nullable String activity;

  /**
   * Creates the rows; nothing is drawn yet.
   *
   * @param terminal an interactive terminal
   * @param lock lock of the output
   */
  LiveRows(Terminal terminal, Object lock) {
    this.terminal = terminal;
    this.lock = lock;
  }

  /** Shows the rows until {@link #stop()}; the cursor has to be at the start of a line. */
  void start(StatusLine line) {
    stop();
    Attributes before = terminal.getAttributes();
    Attributes silent = new Attributes(before);
    // What is typed ahead would land in the output; the next prompt still gets it.
    silent.setLocalFlag(Attributes.LocalFlag.ECHO, false);
    terminal.setAttributes(silent);
    Turn started = new Turn(line, System.nanoTime(), before,
        terminal.handle(Terminal.Signal.WINCH, signal -> resized()),
        Signals.register(TERM, this::terminated));
    turn = started;
    show();
    Thread.ofVirtual().name("live-rows").start(() -> animate(started.startedAt()));
  }

  /** Removes the rows and leaves the terminal as it was. */
  void stop() {
    Turn ended = turn;
    if (ended == null) {
      return;
    }
    hide();
    turn = null;
    activity = null;
    terminal.handle(Terminal.Signal.WINCH, ended.resizeHandler());
    terminal.setAttributes(ended.attributes());
    Signals.unregister(TERM, ended.termHandler());
  }

  /** Tells what goes on; {@code null} while the answer itself shows it. */
  void activity(@Nullable String text) {
    activity = text;
  }

  /** Changes the status line of the running turn. */
  void change(UnaryOperator<StatusLine> change) {
    Turn current = turn;
    if (current != null) {
      turn = new Turn(change.apply(current.line()), current.startedAt(), current.attributes(),
          current.resizeHandler(), current.termHandler());
      draw();
    }
  }

  /** Takes the rows away for a question. */
  void hide() {
    if (drawn != null) {
      drawn.hide();
      drawn.close();
      drawn = null;
    }
  }

  /** Draws the rows again after a question; the cursor has to be at the start of a line. */
  void show() {
    if (turn != null && drawn == null && terminal.getHeight() >= MIN_WINDOW_ROWS) {
      drawn = new Status(terminal);
      draw();
    }
  }

  private void draw() {
    Turn current = turn;
    if (current == null || drawn == null) {
      return;
    }
    int columns = ConsoleText.width(terminal) - 1;
    drawn.update(List.of(ConsoleText.fit(indicator(current.startedAt()), columns),
        current.line().render(columns)));
  }

  private AttributedString indicator(long startedAt) {
    if (activity == null) {
      return AttributedString.EMPTY;
    }
    Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
    int frame = (int) (elapsed.dividedBy(FRAME) % SPINNER.length());
    return new AttributedStringBuilder()
        .append(SPINNER.substring(frame, frame + 1), ConsoleText.MARK_STYLE)
        .append(" " + activity)
        .append(" " + elapsed.toSeconds() + " с · Ctrl+C остановить",
            AttributedStyle.DEFAULT.faint())
        .toAttributedString();
  }

  private void animate(long startedAt) {
    try {
      while (true) {
        Thread.sleep(FRAME);
        synchronized (lock) {
          if (turn == null || turn.startedAt() != startedAt) {
            return;
          }
          draw();
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /**
   * The terminal keeps a cut scroll region after the process. A shutdown hook is too late: that of
   * JLine closes the terminal first.
   */
  private void terminated() {
    synchronized (lock) {
      stop();
    }
    System.exit(TERMINATED);
  }

  /** {@link Status#resize()} would erase lines of the text above the rows (ADR-018). */
  private void resized() {
    synchronized (lock) {
      if (drawn == null) {
        return;
      }
      terminal.puts(Capability.save_cursor);
      terminal.puts(Capability.change_scroll_region, 0, terminal.getHeight() - 1);
      terminal.puts(Capability.restore_cursor);
      terminal.puts(Capability.clr_eos);
      drawn = null;
      show();
    }
  }

  /** What the turn shows and what the terminal gets back after it. */
  private record Turn(StatusLine line, long startedAt, Attributes attributes,
      Terminal.SignalHandler resizeHandler, Object termHandler) {
  }
}
