package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Creates the agent of an {@code agent_create} call.
 *
 * @param definition the agent
 * @param scope where the file lives
 * @param workingDirectory directory of the session
 */
public record CreateAgentCommand(
    AgentDefinition definition,
    WorkflowScope scope,
    Path workingDirectory) {
}
