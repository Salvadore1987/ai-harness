package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code agent.list}.
 *
 * @param agents agents of the project and the global ones
 */
public record AgentListResult(
    List<AgentSummaryDto> agents) {
}
