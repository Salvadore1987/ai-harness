package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code approval.respond}.
 *
 * @param approvalId id from {@code approval.requested}
 * @param answer {@code allow}, {@code always_allow} or {@code reject}; for a plan, carry it out
 *     in {@code manual}, carry it out in {@code accept-edits} or revise it
 * @param comment what the model should know about a rejection; may be absent
 */
public record ApprovalRespondParams(
    @Nullable String approvalId, @Nullable String answer, @Nullable String comment) {
}
