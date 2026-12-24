package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.ProviderId;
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
 * @param knowledgeEnabled whether the session searches the knowledge base
 * @param permissionMode mode of the session; {@code PLAN} becomes {@code MANUAL}, because the
 *     turn has to write the file
 * @param agentAutostart whether agents the model chose start without a question
 */
public record InitProjectCommand(
    SessionId sessionId,
    Path workingDirectory,
    ProviderId provider,
    String model,
    boolean thinkingEnabled,
    boolean toolsSupported,
    boolean memoryEnabled,
    boolean knowledgeEnabled,
    PermissionMode permissionMode,
    boolean agentAutostart) {
}
