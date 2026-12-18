package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * A rules file as it went into the system prompt.
 *
 * @param scope where the file applies
 * @param path absolute path of the file
 * @param chars length of the file text
 * @param truncated whether the text was cut to fit the limit
 */
public record InstructionFile(InstructionScope scope, Path path, int chars, boolean truncated) {
}
