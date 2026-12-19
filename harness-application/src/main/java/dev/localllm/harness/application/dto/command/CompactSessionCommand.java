package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;

/**
 * Compacts the history of a session on request.
 *
 * @param sessionId session to compact
 * @param provider provider of the model
 * @param model model that writes the summary
 * @param workingDirectory directory of the session; an agent engine keeps its history by it
 */
public record CompactSessionCommand(SessionId sessionId, ProviderId provider, String model,
    Path workingDirectory) {
}
