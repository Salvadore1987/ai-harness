package dev.localllm.harness.application.dto.command;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.SessionId;

/**
 * Exports a stored session as a document.
 *
 * @param sessionId session to export
 * @param path target file, relative to the directory of the session or absolute; a directory or
 *     empty for a generated name; {@code null} to return the document without writing a file
 * @param includeThinking whether to include the stored reasoning of the turns
 * @param includeTools whether to include the tool calls and a short line about each result
 * @param includeMemory whether to add the memory the session sees: global and of its project
 * @param includeAgents whether to add the work of the agents under their calls; without the tool
 *     calls there is nothing to add it to
 */
public record ExportSessionCommand(
    SessionId sessionId,
    @Nullable String path,
    boolean includeThinking,
    boolean includeTools,
    boolean includeMemory,
    boolean includeAgents) {
}
