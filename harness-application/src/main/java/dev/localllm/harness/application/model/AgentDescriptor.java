package dev.localllm.harness.application.model;

/**
 * An agent file as a session sees it.
 *
 * @param agent the file
 * @param overridden whether a project agent of the same name is used instead of this global one
 */
public record AgentDescriptor(StoredAgent agent, boolean overridden) {
}
