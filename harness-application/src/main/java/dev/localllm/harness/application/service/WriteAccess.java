package dev.localllm.harness.application.service;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentTree;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * The right of one agent to change files: taken before its first change and held until its work
 * ends, so that of the agents of a turn only one writes at a time.
 */
class WriteAccess implements AutoCloseable {

  private final AgentTree tree;
  private final String agent;
  private final TurnOutputPort output;
  private final TurnCancellation cancellation;
  private @Nullable CompletableFuture<List<String>> request;
  private boolean closed;

  /**
   * Creates the access, without the right yet.
   *
   * @param tree agents of the turn
   * @param agent name of the agent
   * @param output shows that the agent waits
   * @param cancellation cancellation of the agent, ends the wait
   */
  WriteAccess(AgentTree tree, String agent, TurnOutputPort output,
      TurnCancellation cancellation) {
    this.tree = tree;
    this.agent = agent;
    this.output = output;
    this.cancellation = cancellation;
  }

  /**
   * Tells what the agent shares with the others.
   *
   * @return agents of the turn
   */
  AgentTree tree() {
    return tree;
  }

  /**
   * Takes the right unless the agent has it, after those who asked before.
   *
   * @return names of the agents that held it during the wait; empty if there was none
   * @throws InterruptedException if the thread of the call is interrupted
   * @throws CancellationException if the agent is cancelled or its work has ended
   */
  List<String> acquire() throws InterruptedException {
    CompletableFuture<List<String>> right;
    synchronized (this) {
      if (closed) {
        throw new CancellationException();
      }
      if (request == null || request.isCancelled()) {
        request = tree.writing().request(agent);
      } else if (request.isDone()) {
        return List.of();
      }
      right = request;
    }
    Optional<String> writer = tree.writing().holder(right);
    writer.ifPresent(output::onAgentWaiting);
    try {
      return cancellation.await(right);
    } catch (ExecutionException e) {
      throw new IllegalStateException(e);
    } finally {
      if (writer.isPresent()) {
        output.onAgentWaiting(null);
      }
    }
  }

  /** Passes the right on, or stops waiting for it. */
  @Override
  public synchronized void close() {
    closed = true;
    if (request != null) {
      tree.writing().giveBack(request);
      request = null;
    }
  }
}
