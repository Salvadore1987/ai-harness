package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Params of {@code session.modeChanged}: an approved plan moved the session to another mode.
 *
 * @param mode {@code manual} or {@code accept-edits}
 */
public record SessionModeChangedParams(String mode) {
}
