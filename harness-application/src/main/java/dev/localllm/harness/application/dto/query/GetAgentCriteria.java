package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Which agent to read.
 *
 * @param name agent name
 * @param scope where the file lives
 * @param workingDirectory directory of the session
 */
public record GetAgentCriteria(String name, WorkflowScope scope, Path workingDirectory) {
}
