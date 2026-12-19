package dev.localllm.harness.application.service;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Cancellation request shared by {@link CancelTurnService} and the agent loop, which checks it
 * between steps where no model stream is running. Also tells whether a turn runs, so that
 * indexing leaves the model server to the turn.
 */
public class TurnCancellation {

  private final AtomicBoolean requested = new AtomicBoolean();
  private final AtomicInteger running = new AtomicInteger();

  /**
   * Marks the start of a turn and clears a request left over from a previous one.
   */
  public void start() {
    running.incrementAndGet();
    reset();
  }

  /**
   * Marks the end of a turn started with {@link #start()}.
   */
  public void finish() {
    running.decrementAndGet();
  }

  /**
   * Tells whether a turn runs.
   *
   * @return {@code true} between {@link #start()} and {@link #finish()}
   */
  public boolean isTurnRunning() {
    return running.get() > 0;
  }

  /**
   * Clears a request left over from a previous turn.
   */
  public void reset() {
    requested.set(false);
  }

  /**
   * Requests cancellation of the running turn.
   */
  public void request() {
    requested.set(true);
  }

  /**
   * Tells whether cancellation was requested since the last {@link #reset()}.
   *
   * @return {@code true} if the turn should stop
   */
  public boolean isRequested() {
    return requested.get();
  }
}
