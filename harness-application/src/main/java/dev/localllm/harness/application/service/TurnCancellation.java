package dev.localllm.harness.application.service;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.jspecify.annotations.Nullable;

/**
 * Cancellation request shared by {@link CancelTurnService} and the agent loop, which checks it
 * between steps where no model stream is running. Also tells whether a turn runs, so that
 * indexing leaves the model server to the turn.
 *
 * <p>The turns of the chat run one after another and share one instance. A turn that runs next to
 * others gets its own from {@link #forSingleTurn()}.
 */
public class TurnCancellation {

  private final AtomicBoolean requested = new AtomicBoolean();
  private final AtomicInteger running;
  private final boolean singleTurn;
  private volatile @Nullable CompletableFuture<?> awaited;

  /**
   * Creates the cancellation of turns that run one after another.
   */
  public TurnCancellation() {
    this(new AtomicInteger(), false);
  }

  private TurnCancellation(AtomicInteger running, boolean singleTurn) {
    this.running = running;
    this.singleTurn = singleTurn;
  }

  /**
   * Creates the cancellation of one turn that may run next to others: it is requested on its own,
   * also before the turn starts, while {@link #isTurnRunning()} counts the turns of both.
   *
   * @return cancellation for a single turn
   */
  public TurnCancellation forSingleTurn() {
    return new TurnCancellation(running, true);
  }

  /**
   * Marks the start of a turn and clears a request left over from a previous one. The
   * cancellation of a single turn has no previous one, so its request is kept.
   */
  public void start() {
    running.incrementAndGet();
    if (!singleTurn) {
      reset();
    }
  }

  /**
   * Marks the end of a turn started with {@link #start()}.
   */
  public void finish() {
    running.decrementAndGet();
  }

  /**
   * Tells whether a turn runs, of this cancellation or of one that shares its count.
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
   * Requests cancellation of the running turn and ends the wait of {@link #await}.
   */
  public void request() {
    requested.set(true);
    CompletableFuture<?> answer = awaited;
    if (answer != null) {
      answer.cancel(false);
    }
  }

  /**
   * Waits for an answer of the user, one at a time; a cancellation request cancels the answer.
   *
   * @param answer the expected answer
   * @param <T> type of the answer
   * @return the answer
   * @throws InterruptedException if the thread of the call is interrupted; the answer is cancelled
   * @throws ExecutionException if the answer failed
   */
  public <T> T await(CompletableFuture<T> answer)
      throws InterruptedException, ExecutionException {
    awaited = answer;
    try {
      // The request may have come before the answer was registered.
      if (isRequested()) {
        answer.cancel(false);
      }
      return answer.get();
    } catch (InterruptedException e) {
      answer.cancel(false);
      throw e;
    } finally {
      awaited = null;
    }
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
