package dev.localllm.harness.application.model;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * An agent file.
 *
 * @param name name of the file without its extension
 * @param scope where the file lives
 * @param file absolute path of the file
 * @param definition the agent, {@code null} if the file cannot be read
 * @param error why the file cannot be read, {@code null} if it can
 * @param revision hash of the file, tells a file changed since it was read
 */
public record StoredAgent(
    String name,
    WorkflowScope scope,
    Path file,
    @Nullable AgentDefinition definition,
    @Nullable String error,
    String revision) {
}
