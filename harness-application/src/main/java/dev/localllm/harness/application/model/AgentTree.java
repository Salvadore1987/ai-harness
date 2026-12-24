package dev.localllm.harness.application.model;

import java.util.concurrent.locks.ReentrantLock;

/**
 * What the agents that one turn of the chat calls have in common.
 *
 * @param questions held while the user is asked: there is one open question at most
 * @param seats one for every agent at work
 * @param writing the right to change files, which one agent holds until the end of its work
 */
public record AgentTree(ReentrantLock questions, Permits seats, Permits writing) {

  /**
   * Creates the tree of a turn.
   *
   * @param maxParallel how many agents may work at a time
   */
  public AgentTree(int maxParallel) {
    this(new ReentrantLock(true), new Permits(maxParallel), new Permits(1));
  }
}
