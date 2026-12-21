package dev.localllm.harness.application.model;

import java.time.Duration;

import org.jspecify.annotations.Nullable;

/**
 * What a workflow run knows about a node it has entered. The answer, the outcome, the usage and
 * the time are those of the last completed visit, also while the node is visited again.
 *
 * @param status state of the last visit
 * @param visits number of visits
 * @param visitsBeforeResume visits made before the run was last resumed; the limit of the node
 *     does not count them
 * @param question filled prompt of a decision, {@code null} for an agent
 * @param answer answer of the agent or comment of the user
 * @param outcome the chosen outcome
 * @param usage tokens of an agent
 * @param elapsed working time of an agent
 * @param failure why the last visit failed, {@code null} if it did not
 */
public record NodeState(
    NodeStatus status,
    int visits,
    int visitsBeforeResume,
    @Nullable String question,
    @Nullable String answer,
    @Nullable String outcome,
    @Nullable TokenUsage usage,
    @Nullable Duration elapsed,
    @Nullable NodeFailure failure) {

  /** A node before its first visit. */
  public static final NodeState NEW =
      new NodeState(NodeStatus.RUNNING, 0, 0, null, null, null, null, null, null);

  /**
   * Starts a visit of an agent.
   *
   * @return the next state
   */
  public NodeState started() {
    return new NodeState(NodeStatus.RUNNING, visits + 1, visitsBeforeResume, null, answer,
        outcome, usage, elapsed, null);
  }

  /**
   * Starts a visit of a decision.
   *
   * @param text what the user is asked
   * @return the next state
   */
  public NodeState asking(String text) {
    return new NodeState(NodeStatus.WAITING, visits + 1, visitsBeforeResume, text, answer,
        outcome, usage, elapsed, null);
  }

  /**
   * Passes a join once all its branches have arrived.
   *
   * @param chosen its single outcome
   * @return the next state
   */
  public NodeState passed(String chosen) {
    return new NodeState(NodeStatus.COMPLETED, visits + 1, visitsBeforeResume, null, null, chosen,
        null, null, null);
  }

  /**
   * Ends a visit with the result of an agent.
   *
   * @param result the result with an outcome
   * @return the next state
   */
  public NodeState completed(NodeResult result) {
    return new NodeState(NodeStatus.COMPLETED, visits, visitsBeforeResume, null, result.answer(),
        result.outcome(), result.usage(), result.elapsed(), null);
  }

  /**
   * Ends a visit with the decision of the user.
   *
   * @param chosen the outcome
   * @param comment what the user wrote
   * @return the next state
   */
  public NodeState decided(String chosen, String comment) {
    return new NodeState(NodeStatus.COMPLETED, visits, visitsBeforeResume, question, comment,
        chosen, null, null, null);
  }

  /**
   * Ends a visit without a result.
   *
   * @param stopped {@code FAILED} or {@code CANCELLED}
   * @param reason why it failed, {@code null} for a cancelled one
   * @return the next state
   */
  public NodeState stopped(NodeStatus stopped, @Nullable NodeFailure reason) {
    return new NodeState(stopped, visits, visitsBeforeResume, question, answer, outcome, usage,
        elapsed, reason);
  }

  /**
   * Lets the node use its whole visit limit again.
   *
   * @return the next state
   */
  public NodeState resumed() {
    return new NodeState(status, visits, visits, question, answer, outcome, usage, elapsed,
        failure);
  }
}
