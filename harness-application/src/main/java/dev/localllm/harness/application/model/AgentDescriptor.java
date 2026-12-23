package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * An agent as listed for the user and the model.
 *
 * @param name its name
 * @param description when to use the agent
 * @param scope global or project
 * @param file absolute path of its file
 */
public record AgentDescriptor(AgentName name, String description, WorkflowScope scope,
    Path file) {
}
