package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Which agent to read.
 *
 * @param name agent name
 * @param scope where the file lives, {@code null} for the agent the session uses
 * @param workingDirectory directory of the session
 */
public record GetAgentCriteria(String name, @Nullable WorkflowScope scope,
    Path workingDirectory) {
}
