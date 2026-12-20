package dev.localllm.harness.application.dto.result;

import java.util.List;

import dev.localllm.harness.application.model.NodeEvent;
import dev.localllm.harness.application.model.WorkflowRun;

/**
 * A run with everything its agents did.
 *
 * @param run the last snapshot
 * @param events the feed
 */
public record WorkflowRunResult(WorkflowRun run, List<NodeEvent> events) {
}
