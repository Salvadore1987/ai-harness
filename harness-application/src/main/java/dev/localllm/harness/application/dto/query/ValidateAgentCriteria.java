package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import dev.localllm.harness.application.model.AgentDefinition;

/**
 * Which agent to check.
 *
 * @param definition the agent, stored or not
 * @param workingDirectory directory of the session, tells the visible skills
 */
public record ValidateAgentCriteria(AgentDefinition definition, Path workingDirectory) {
}
