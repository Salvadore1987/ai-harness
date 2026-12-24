package dev.localllm.harness.application.model;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * Agents to describe, without formatting.
 *
 * @param project the project that sees the agents; {@code null} outside a project
 * @param createdAt time of the document
 * @param agents the agents by name
 */
public record AgentsDocument(@Nullable Path project, Instant createdAt, List<Entry> agents) {

  /**
   * An agent with its mistakes.
   *
   * @param agent the agent file
   * @param problems broken rules and warnings; empty for a file that cannot be read
   */
  public record Entry(StoredAgent agent, List<AgentProblem> problems) {
  }
}
