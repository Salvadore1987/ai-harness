package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of the methods about one run.
 *
 * @param runId id of the run
 */
public record WorkflowRunIdParams(
    @Nullable String runId) {
}
