package dev.localllm.harness.infrastructure.in.rpc.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.jspecify.annotations.Nullable;

/**
 * A run in {@code workflow.run.list}.
 *
 * @param runId id of the run
 * @param workflowName name of the workflow
 * @param input task of the run
 * @param status state in lower case
 * @param result answer of the last node of a completed run
 * @param startedAt start, ISO-8601
 * @param finishedAt end or stop, ISO-8601
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record WorkflowRunSummaryDto(
    String runId,
    String workflowName,
    String input,
    String status,
    @Nullable String result,
    String startedAt,
    @Nullable String finishedAt) {
}
