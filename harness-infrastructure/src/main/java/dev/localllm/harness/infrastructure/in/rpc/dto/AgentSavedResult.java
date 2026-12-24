package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code agent.save}.
 *
 * @param revision new revision of the file
 * @param problems problems of the agent
 */
public record AgentSavedResult(
    String revision,
    List<AgentProblemDto> problems) {
}
