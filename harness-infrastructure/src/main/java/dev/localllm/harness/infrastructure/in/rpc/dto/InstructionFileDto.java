package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * A rules file in {@code context.usage}.
 *
 * @param scope {@code global} or {@code project}
 * @param path absolute path of the file
 * @param chars length of the file text
 * @param truncated whether the text was cut to fit the limit
 */
public record InstructionFileDto(String scope, String path, int chars, boolean truncated) {
}
