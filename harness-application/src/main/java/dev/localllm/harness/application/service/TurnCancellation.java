package dev.localllm.harness.application.service;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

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
  private final Runnable onRequest;
  private final Set<TurnCancellation> subAgents = ConcurrentHashMap.newKeySet();
  private final Set<CompletableFuture<?>> awaited = ConcurrentHashMap.newKeySet();

  /**
   * Creates the cancellation of turns that run one after another.
   */
  public TurnCancellation() {
    this(new AtomicInteger(), false, () -> { });
  }

  private TurnCancellation(AtomicInteger running, boolean singleTurn, Runnable onRequest) {
    this.running = running;
    this.singleTurn = singleTurn;
    this.onRequest = onRequest;
  }

  /**
   * Creates the cancellation of one turn that may run next to others: it is requested on its own,
   * also before the turn starts, while {@link #isTurnRunning()} counts the turns of both.
   *
   * @return cancellation for a single turn
   */
  public TurnCancellation forSingleTurn() {
    return new TurnCancellation(running, true, () -> { });
  }

  /**
   * Creates the cancellation of an agent that works for this turn: a request to this one, made
   * before or later, is a request to it as well.
   *
   * @param onRequest interrupts what the agent waits for
   * @return cancellation of the agent, to be given back to {@link #release}
   */
  TurnCancellation forSubAgent(Runnable onRequest) {
    TurnCancellation agent = new TurnCancellation(running, true, onRequest);
    subAgents.add(agent);
    if (isRequested()) {
      agent.request();
    }
    return agent;
  }

  /**
   * Forgets an agent that has finished.
   *
   * @param agent its cancellation
   */
  void release(TurnCancellation agent) {
    subAgents.remove(agent);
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
   * Requests cancellation of the running turn and of its agents and ends every wait of
   * {@link #await}.
   */
  public void request() {
    requested.set(true);
    awaited.forEach(answer -> answer.cancel(false));
    onRequest.run();
    subAgents.forEach(TurnCancellation::request);
  }

  /**
   * Waits for an answer of the user or for other agents; a cancellation request cancels the
   * answer. The calls of one turn may wait at the same time.
   *
   * @param answer the expected answer
   * @param <T> type of the answer
   * @return the answer
   * @throws InterruptedException if the thread of the call is interrupted; the answer is cancelled
   * @throws ExecutionException if the answer failed
   */
  @SuppressWarnings("UndefinedEquals") // the set holds the very futures that wait
  public <T> T await(CompletableFuture<T> answer)
      throws InterruptedException, ExecutionException {
    awaited.add(answer);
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
      awaited.remove(answer);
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
