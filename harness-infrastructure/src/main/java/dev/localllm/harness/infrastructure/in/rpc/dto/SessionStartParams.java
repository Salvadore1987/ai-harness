package dev.localllm.harness.infrastructure.in.rpc.dto;

import org.jspecify.annotations.Nullable;

/**
 * Params of {@code session.start}.
 *
 * @param cwd project directory, absolute
 * @param provider {@code ollama} or {@code anthropic}; the current provider when absent
 * @param model model tag; the current model when absent
 * @param mode a mode as in {@code mode.set}; when absent, {@code manual} in a project and
 *     {@code chat} elsewhere
 * @param memory whether the session uses the long-term memory; it also becomes the default of
 *     the connection, for {@code provider.switch} and the sessions started or resumed without
 *     it; absent for the current default, at first {@code harness.memory.enabled}
 * @param knowledge whether the session searches the knowledge base, with the same effect on the
 *     default; at first {@code harness.knowledge.enabled}
 * @param agentAutostart whether agents the model chose start without a question, with the same
 *     effect on the default; at first {@code harness.agent.autostart}
 */
public record SessionStartParams(
    @Nullable String cwd,
    @Nullable String provider,
    @Nullable String model,
    @Nullable String mode,
    @Nullable Boolean memory,
    @Nullable Boolean knowledge,
    @Nullable Boolean agentAutostart) {
}
