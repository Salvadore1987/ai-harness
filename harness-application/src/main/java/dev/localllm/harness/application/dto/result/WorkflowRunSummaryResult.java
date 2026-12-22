package dev.localllm.harness.application.dto.result;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowRunId;
import dev.localllm.harness.application.model.WorkflowRunStatus;

/**
 * A run in a list, or how its execution ended.
 *
 * @param runId id of the run
 * @param workflowName name of the workflow
 * @param input task of the run
 * @param status state of the run
 * @param result answer of the last node of a completed run
 * @param startedAt when the run was started
 * @param finishedAt when the run ended or was stopped
 */
public record WorkflowRunSummaryResult(
    WorkflowRunId runId,
    String workflowName,
    String input,
    WorkflowRunStatus status,
    @Nullable String result,
    Instant startedAt,
    @Nullable Instant finishedAt) {
}
