package dev.localllm.harness.application.dto.result;

import java.util.List;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentProblem;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * An agent file with its mistakes.
 *
 * @param name agent name
 * @param scope where the file lives
 * @param definition the agent, {@code null} if the file cannot be read
 * @param error why the file cannot be read, {@code null} if it can
 * @param revision revision to base a change on
 * @param workflows names of the workflows of the project and the global ones that name the agent
 * @param problems broken rules and warnings
 */
public record AgentResult(
    String name,
    WorkflowScope scope,
    @Nullable AgentDefinition definition,
    @Nullable String error,
    String revision,
    List<String> workflows,
    List<AgentProblem> problems) {
}
