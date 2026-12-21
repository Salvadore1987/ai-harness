package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code workflow.run.list}.
 *
 * @param runs runs of the directory, newest first
 */
public record WorkflowRunListResult(
    List<WorkflowRunSummaryDto> runs) {
}
