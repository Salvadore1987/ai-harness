package dev.localllm.harness.application.service;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentSeat;
import dev.localllm.harness.application.model.AgentTree;
import dev.localllm.harness.application.model.WriteRight;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Place of one agent in the tree of its turn: its seat and its right to change files. The right
 * is taken before its first change and held until its work ends. While the agent waits, for the
 * right or for the agents it called, its seat is free for others: an agent that keeps the seat
 * could wait for one that needs it.
 */
class AgentPlace implements AutoCloseable {

  private final AgentSeat seat;
  private final WriteRight.Writer writer;
  private final TurnOutputPort output;
  private final TurnCancellation cancellation;
  private WriteRight.@Nullable Request request;
  private boolean closed;

  /**
   * Creates the place, without the right yet.
   *
   * @param seat seat of the agent, which whoever took it closes
   * @param agent name of the agent
   * @param caller place of the agent that called it, {@code null} if none did
   * @param output shows that the agent waits
   * @param cancellation cancellation of the agent, ends the waits
   */
  AgentPlace(AgentSeat seat, String agent, @Nullable AgentPlace caller, TurnOutputPort output,
      TurnCancellation cancellation) {
    this.seat = seat;
    this.writer = new WriteRight.Writer(agent, caller == null ? null : caller.writer);
    this.output = output;
    this.cancellation = cancellation;
  }

  /**
   * Tells what the agent shares with the others.
   *
   * @return agents of the turn
   */
  AgentTree tree() {
    return seat.tree();
  }

  /**
   * Leaves the seat while the agent waits for one it called, until {@link #goOn}.
   */
  void leave() {
    seat.leave();
  }

  /**
   * Waits for the seat at the start or after {@link #leave}. A cancellation ends the wait; the
   * turn of the agent looks at it before its next step.
   */
  @SuppressWarnings("PMD.EmptyCatchBlock") // there is nothing left to wait for
  void goOn() {
    try {
      cancellation.await(seat.take());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (CancellationException e) {
      // Cancelled, or another call of the agent waits again and takes the seat after that.
    } catch (ExecutionException e) {
      throw new IllegalStateException(e);
    }
  }

  /**
   * Takes the right to change files unless the agent has it.
   *
   * @return names of the agents that held it during the wait; empty if there was none
   * @throws InterruptedException if the thread of the call is interrupted
   * @throws CancellationException if the agent is cancelled or its work has ended
   */
  List<String> acquireWriting() throws InterruptedException {
    WriteRight writing = tree().writing();
    WriteRight.Request right;
    synchronized (this) {
      if (closed) {
        throw new CancellationException();
      }
      if (request == null || request.granted().isCancelled()) {
        request = writing.request(writer);
      } else if (request.granted().isDone()) {
        return List.of();
      }
      right = request;
    }
    Optional<String> holder = writing.holder(right);
    if (holder.isEmpty()) {
      return await(right);
    }
    output.onAgentWaiting(holder.get());
    leave();
    List<String> writers;
    try {
      writers = await(right);
    } finally {
      goOn();
      output.onAgentWaiting(null);
    }
    if (cancellation.isRequested()) {
      throw new CancellationException();
    }
    return writers;
  }

  private List<String> await(WriteRight.Request right) throws InterruptedException {
    try {
      return cancellation.await(right.granted());
    } catch (ExecutionException e) {
      throw new IllegalStateException(e);
    }
  }

  /** Passes the right on, or stops waiting for it. */
  @Override
  public synchronized void close() {
    closed = true;
    if (request != null) {
      tree().writing().giveBack(request);
      request = null;
    }
  }
}
