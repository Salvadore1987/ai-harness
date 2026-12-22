package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code workflow.list}.
 *
 * @param workflows workflows the directory sees
 */
public record WorkflowListResult(
    List<WorkflowSummaryDto> workflows) {
}
