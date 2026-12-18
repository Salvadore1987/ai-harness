package dev.localllm.harness.application.dto.command;

/**
 * Adds a provider or changes a stored one.
 *
 * @param mode whether the provider is new
 * @param draft the configuration as entered
 */
public record SaveProviderCommand(Mode mode, ProviderDraft draft) {

  /**
   * Whether a save adds a provider or changes one.
   */
  public enum Mode {
    /** Adds a provider; its id must not be stored yet. */
    CREATE,
    /** Changes a stored provider; its preset stays. */
    UPDATE
  }
}
