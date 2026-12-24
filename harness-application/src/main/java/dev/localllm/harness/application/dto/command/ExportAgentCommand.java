package dev.localllm.harness.application.dto.command;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.WorkflowScope;

/**
 * Exports an agent to a file of its own.
 *
 * @param name agent name
 * @param scope where the agent lives, {@code null} for the one the directory uses
 * @param workingDirectory directory of the session
 * @param modelInherit whether to write {@code model: inherit} for Claude Code and keep the model
 *     in {@code harness-model}
 * @param baseDirectory directory a relative {@code path} is resolved against
 * @param path file to write; {@code null} writes nothing, blank or a directory gets
 *     {@code <name>.md}
 * @param overwrite whether an existing file is replaced
 */
public record ExportAgentCommand(
    String name,
    @Nullable WorkflowScope scope,
    Path workingDirectory,
    boolean modelInherit,
    Path baseDirectory,
    @Nullable String path,
    boolean overwrite) {
}
