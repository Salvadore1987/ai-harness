package dev.localllm.harness.application.dto.command;

import dev.localllm.harness.application.model.ProviderId;

/**
 * Switches the CLI to another LLM provider.
 *
 * @param provider target provider
 */
public record SwitchProviderCommand(ProviderId provider) {
}
