package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * Something an agent did during a visit of its node.
 *
 * @param node id of the node
 * @param visit number of the visit, from 1
 * @param kind what happened
 * @param text reasoning or answer: a fragment while it is streamed, the whole text in the feed;
 *     for {@code AGENT_WAITING} the name of the agent that changes files, {@code null} when the
 *     wait is over
 * @param call the tool call of {@code TOOL_CALL}
 * @param result the outcome of {@code TOOL_RESULT}
 * @param failure why the visit failed, for {@code FAILURE}
 * @param subAgent the agent that did it, if the agent of the node called it; {@code null} for the
 *     agent of the node itself
 */
public record NodeEvent(
    String node,
    int visit,
    Kind kind,
    @Nullable String text,
    @Nullable ToolCall call,
    @Nullable ToolResult result,
    @Nullable NodeFailure failure,
    @Nullable SubAgentCall subAgent) {

  /** What an agent can do. */
  public enum Kind {
    /** The agent reasoned. */
    THINKING,
    /** The agent wrote a part of its answer. */
    CONTENT,
    /** The agent called a tool. */
    TOOL_CALL,
    /** The call ended. */
    TOOL_RESULT,
    /** The visit failed: the feed keeps every failure, the state of the node only the last. */
    FAILURE,
    /** A called agent waits for the right to change files; shown, not kept in the feed. */
    AGENT_WAITING
  }
}
