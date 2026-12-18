package dev.localllm.harness.application.dto.result;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;

/**
 * A provider as shown to the user.
 *
 * @param provider the provider
 * @param kind protocol the provider speaks
 * @param displayName name of the provider for people
 * @param available whether requests can be sent to it
 * @param active whether it is the provider of the current session
 * @param defaultModel model a new session of this provider starts with
 */
public record ProviderSummaryResult(
    ProviderId provider,
    ProviderKind kind,
    String displayName,
    boolean available,
    boolean active,
    String defaultModel) {
}
