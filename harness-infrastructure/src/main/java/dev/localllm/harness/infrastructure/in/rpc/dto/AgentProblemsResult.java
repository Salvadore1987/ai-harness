package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code agent.validate}.
 *
 * @param problems problems of the agent
 */
public record AgentProblemsResult(
    List<AgentProblemDto> problems) {
}
