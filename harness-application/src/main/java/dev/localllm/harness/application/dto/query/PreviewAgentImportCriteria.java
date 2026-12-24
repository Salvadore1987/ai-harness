package dev.localllm.harness.application.dto.query;

import java.nio.file.Path;

/**
 * Which file to import an agent from.
 *
 * @param file absolute path of the file
 * @param workingDirectory directory of the session
 */
public record PreviewAgentImportCriteria(Path file, Path workingDirectory) {
}
