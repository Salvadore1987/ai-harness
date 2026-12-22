package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code workflow.run.get}.
 *
 * @param run the snapshot
 * @param events the stored feed: texts whole, in order
 */
public record WorkflowRunGetResult(
    WorkflowRunDto run, List<WorkflowRunEventParams> events) {
}
