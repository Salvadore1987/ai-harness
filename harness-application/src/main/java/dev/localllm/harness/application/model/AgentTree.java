package dev.localllm.harness.application.model;

import java.util.concurrent.locks.ReentrantLock;

/**
 * What all agents have in common that one turn of the chat or one visit of a workflow node runs,
 * also those that its agents call.
 *
 * @param questions held while the user is asked: there is one open question at most
 * @param seats one for every agent at work, taken through {@link AgentSeat}
 * @param writing the right to change files
 */
public record AgentTree(ReentrantLock questions, Permits seats, WriteRight writing) {

  /**
   * Creates the tree of a turn.
   *
   * @param maxParallel how many agents may work at a time
   */
  public AgentTree(int maxParallel) {
    this(new ReentrantLock(true), new Permits(maxParallel), new WriteRight());
  }
}
