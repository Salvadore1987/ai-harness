package dev.localllm.harness.application.dto.result;

import java.util.List;

import dev.localllm.harness.application.model.AgentProblem;

/**
 * A written agent file.
 *
 * @param revision its new revision
 * @param problems broken rules and warnings
 */
public record SavedAgentResult(String revision, List<AgentProblem> problems) {
}
