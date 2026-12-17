package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Result of {@code answer.save}.
 *
 * @param file absolute path of the written file
 * @param characters number of written characters
 */
public record SavedAnswerDto(String file, int characters) {
}
