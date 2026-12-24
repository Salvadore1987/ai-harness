package dev.localllm.harness.application.service;

/**
 * How many agents of one turn may work at a time. The limit belongs to the process and can be
 * changed while it runs; a turn keeps the one it started with.
 */
public class AgentParallelLimit {

  /** Largest limit. */
  public static final int MAX = 16;

  private volatile int maxParallel;

  /**
   * Creates the limit.
   *
   * @param maxParallel initial value, from 1 to {@link #MAX}
   */
  public AgentParallelLimit(int maxParallel) {
    this.maxParallel = checked(maxParallel);
  }

  /**
   * Tells the limit.
   *
   * @return agents that may work at a time
   */
  public int get() {
    return maxParallel;
  }

  /**
   * Changes the limit of the next turns.
   *
   * @param value from 1 to {@link #MAX}
   * @throws IllegalArgumentException if the value is out of range
   */
  public void set(int value) {
    maxParallel = checked(value);
  }

  private static int checked(int value) {
    if (value < 1 || value > MAX) {
      throw new IllegalArgumentException(
          "The number of parallel agents must be from 1 to " + MAX + ", not " + value);
    }
    return value;
  }
}
