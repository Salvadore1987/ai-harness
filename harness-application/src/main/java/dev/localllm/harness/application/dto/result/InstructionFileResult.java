package dev.localllm.harness.application.dto.result;

import java.nio.file.Path;

import dev.localllm.harness.application.model.InstructionScope;

/**
 * A rules file in the system prompt.
 *
 * @param scope where the file applies
 * @param path absolute path of the file
 * @param chars length of the file text
 * @param truncated whether the text was cut to fit the limit
 */
public record InstructionFileResult(
    InstructionScope scope, Path path, int chars, boolean truncated) {
}
