package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * A rules file as it is stored.
 *
 * @param scope where the file applies
 * @param path absolute path of the file
 * @param content file text, not blank
 */
public record InstructionSource(InstructionScope scope, Path path, String content) {
}
