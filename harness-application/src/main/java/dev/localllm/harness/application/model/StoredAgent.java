package dev.localllm.harness.application.model;

import org.jspecify.annotations.Nullable;

/**
 * An agent file.
 *
 * @param name name of the file without its extension
 * @param scope where the file lives
 * @param definition the agent, {@code null} if the file cannot be read
 * @param error why the file cannot be read, {@code null} if it can
 * @param revision hash of the file, tells a file changed since it was read
 */
public record StoredAgent(
    String name,
    WorkflowScope scope,
    @Nullable AgentDefinition definition,
    @Nullable String error,
    String revision) {
}
