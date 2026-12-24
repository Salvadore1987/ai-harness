package dev.localllm.harness.application.model;

import java.util.concurrent.CompletableFuture;

/**
 * Seat of one agent among those that work at a time. The agent leaves it while it waits for other
 * agents: they may need the seat to finish. An agent engine makes several calls at once, so the
 * seat is taken again only when none of them waits any more.
 */
public final class AgentSeat {

  private final AgentTree tree;
  private CompletableFuture<Void> request = CompletableFuture.completedFuture(null);
  /** The agent has not taken the seat yet. */
  private int absences = 1;
  private boolean closed;

  /**
   * Creates the seat of an agent that has not started: it is not taken yet.
   *
   * @param tree agents that share the seats
   */
  public AgentSeat(AgentTree tree) {
    this.tree = tree;
  }

  /**
   * Tells who shares the seats.
   *
   * @return agents of the turn
   */
  public AgentTree tree() {
    return tree;
  }

  /**
   * Takes the seat for a start, or again after {@link #leave}.
   *
   * @return completed when the agent may work; cancelled if another call of the agent leaves the
   *     seat meanwhile, and so will take it again itself
   */
  public synchronized CompletableFuture<Void> take() {
    absences--;
    if (absences == 0 && !closed) {
      request = tree.seats().request();
    }
    return request;
  }

  /**
   * Leaves the seat to other agents until {@link #take}.
   */
  public synchronized void leave() {
    if (absences == 0 && !closed) {
      tree.seats().giveBack(request);
    }
    absences++;
  }

  /**
   * Gives the seat up when the agent has ended.
   */
  public synchronized void close() {
    if (absences == 0 && !closed) {
      tree.seats().giveBack(request);
    }
    closed = true;
  }
}
