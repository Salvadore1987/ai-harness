package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code workflow.run.resume}.
 *
 * @param runId id of the run
 * @param reload whether to take the workflow file as it is now; absent means the copy of the run
 */
public record WorkflowRunResumeParams(
    @Nullable String runId,
    @Nullable Boolean reload) {
}
