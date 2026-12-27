package dev.localllm.harness.infrastructure.out.console;

import java.io.PrintWriter;
import java.io.Writer;

/**
 * Writer of the terminal that can keep the output back, so that agents at work do not write into
 * the question another one asks.
 */
final class HoldableWriter extends Writer {

  private final PrintWriter target;
  private final StringBuilder held = new StringBuilder();
  private boolean holding;
  private long changes;

  /**
   * Creates the writer.
   *
   * @param target writer of the terminal
   */
  HoldableWriter(PrintWriter target) {
    this.target = target;
  }

  /** Keeps the following output back. */
  synchronized void hold() {
    holding = true;
    changes++;
  }

  /** Changes with every output and every question, so equal numbers mean nothing came between. */
  synchronized long changes() {
    return changes;
  }

  /** Writes what was kept back and goes on writing at once. */
  synchronized void release() {
    holding = false;
    target.append(held);
    target.flush();
    held.setLength(0);
  }

  @Override
  public synchronized void write(char[] text, int offset, int length) {
    changes++;
    if (holding) {
      held.append(text, offset, length);
    } else {
      target.write(text, offset, length);
    }
  }

  @Override
  public synchronized void flush() {
    target.flush();
  }

  @Override
  public void close() {
    flush();
  }
}
