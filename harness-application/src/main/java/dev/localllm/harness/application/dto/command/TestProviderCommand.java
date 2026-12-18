package dev.localllm.harness.application.dto.command;

/**
 * Tries a provider configuration.
 *
 * @param draft the configuration as entered
 */
public record TestProviderCommand(ProviderDraft draft) {
}
