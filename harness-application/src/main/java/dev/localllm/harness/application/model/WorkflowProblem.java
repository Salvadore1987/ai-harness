package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * A mistake that keeps a workflow from running.
 *
 * @param kind the broken rule
 * @param node id of the node, {@code null} for the workflow as a whole
 * @param detail the wrong value: a field, an outcome, a tool or another node, if there is one
 */
public record WorkflowProblem(Kind kind, @Nullable String node, @Nullable String detail) {

  /** Rules of a workflow. */
  public enum Kind {
    /** The name cannot be a file name. */
    INVALID_NAME,
    /** There are no nodes. */
    NO_NODES,
    /** The first node is not set or does not exist. */
    UNKNOWN_START,
    /** The id has other characters than allowed or is reserved. */
    INVALID_NODE_ID,
    /** The type of the node needs the field. */
    FIELD_REQUIRED,
    /** The type of the node, or a node with an agent, does not use the field. */
    FIELD_NOT_ALLOWED,
    /** The project sees no agent with this name. */
    UNKNOWN_AGENT,
    /** The file of the agent cannot be read or has mistakes. */
    INVALID_AGENT,
    /** The visit limit is out of range. */
    INVALID_MAX_VISITS,
    /** {@code onLimit} names no decision node. */
    INVALID_ON_LIMIT,
    /** The tool works with the chat or the user and cannot run in a node. */
    TOOL_NOT_ALLOWED,
    /** The node has no outcome. */
    NO_OUTCOMES,
    /** A join has other outcomes than the single {@code done}. */
    INVALID_JOIN_OUTCOMES,
    /** The name of the outcome has other characters than allowed. */
    INVALID_OUTCOME,
    /** The outcome leads nowhere. */
    OUTCOME_WITHOUT_TARGET,
    /** The outcome names the same node twice. */
    DUPLICATE_TARGET,
    /** The outcome leads to a node that does not exist. */
    UNKNOWN_TARGET,
    /** The template uses a name that is neither the input nor a node. */
    UNKNOWN_TEMPLATE_NAME,
    /** No path from the first node leads here. */
    UNREACHABLE,
    /** No path from here leads to the end. */
    NO_PATH_TO_END,
    /** A fork leads straight to a join: the branch is empty. */
    EMPTY_BRANCH,
    /** A branch reaches the end or goes back to its fork without a join. */
    BRANCH_LEAVES_FORK,
    /** A branch forks again. */
    NESTED_FORK,
    /** Two branches of a fork have a common node. */
    SHARED_BRANCH_NODE,
    /** The branches of a fork do not meet in one join. */
    BRANCHES_DO_NOT_MEET,
    /** A node outside the branch leads into it. */
    BRANCH_ENTERED_FROM_OUTSIDE,
    /** A node outside the branches leads to their join. */
    JOIN_ENTERED_FROM_OUTSIDE,
    /** No fork leads to the join. */
    JOIN_WITHOUT_FORK,
    /** More than one branch of a fork can change files. */
    PARALLEL_WRITERS,
    /** The provider is not configured. */
    PROVIDER_NOT_FOUND,
    /** The provider cannot be used now. */
    PROVIDER_UNAVAILABLE,
    /** The provider does not offer the model. */
    MODEL_NOT_FOUND,
    /** The node needs tools, but the model cannot call them. */
    MODEL_WITHOUT_TOOLS,
    /** The node asks for thinking, but the model cannot think. */
    MODEL_WITHOUT_THINKING,
    /** The tool is not registered. */
    TOOL_NOT_FOUND,
    /** A warning: the node can search, but the project sees no enabled collection. */
    NO_KNOWLEDGE
  }
}
