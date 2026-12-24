package dev.localllm.harness.application.dto.result;

/**
 * The autostart switch of a session after a change.
 *
 * @param enabled whether agents the model chose start without a question
 */
public record AgentAutostartResult(boolean enabled) {
}
