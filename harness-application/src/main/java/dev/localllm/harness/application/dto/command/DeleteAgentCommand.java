package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Deletes an agent file.
 *
 * @param name agent name
 * @param scope where the file lives
 * @param workingDirectory directory of the session
 */
public record DeleteAgentCommand(String name, WorkflowScope scope, Path workingDirectory) {
}
