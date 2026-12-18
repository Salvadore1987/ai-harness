package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.model.SessionId;

/**
 * Creates or extends the {@code INIT.md} rules file of the project.
 *
 * @param sessionId session the agent turn belongs to
 * @param workingDirectory project directory
 * @param provider provider of the model
 * @param model model that studies the project
 * @param thinkingEnabled whether reasoning is requested
 * @param toolsSupported whether the model can call tools; without them a template is created
 * @param memoryEnabled whether the long-term memory is in the system prompt
 */
public record InitProjectCommand(
    SessionId sessionId,
    Path workingDirectory,
    LlmProvider provider,
    String model,
    boolean thinkingEnabled,
    boolean toolsSupported,
    boolean memoryEnabled) {
}
