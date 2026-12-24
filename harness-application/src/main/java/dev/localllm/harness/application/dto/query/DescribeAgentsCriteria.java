package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * Asks for one document about all agents of a directory.
 *
 * @param workingDirectory directory of the session
 * @param baseDirectory directory a relative {@code path} is resolved against
 * @param path file to write; {@code null} writes nothing, blank or a directory gets
 *     {@code harness-agents.md}
 * @param overwrite whether an existing file is replaced
 */
public record DescribeAgentsCriteria(
    Path workingDirectory,
    Path baseDirectory,
    @Nullable String path,
    boolean overwrite) {
}
