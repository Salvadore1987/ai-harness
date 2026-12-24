package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Writes an agent file.
 *
 * @param definition the agent, maybe a draft with mistakes
 * @param scope where the file lives
 * @param workingDirectory directory of the session
 * @param revision revision the change is based on, {@code null} for a new file
 */
public record SaveAgentCommand(
    AgentDefinition definition,
    WorkflowScope scope,
    Path workingDirectory,
    @Nullable String revision) {
}
