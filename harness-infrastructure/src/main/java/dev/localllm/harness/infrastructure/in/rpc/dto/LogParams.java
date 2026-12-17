package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of {@code log}: a message for the user, not the file log.
 *
 * @param level {@code info} or {@code warn}
 * @param message text in Russian
 */
public record LogParams(String level, String message) {
}
