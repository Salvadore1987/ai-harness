package dev.localllm.harness.application.port.out;

import dev.localllm.harness.application.model.ProviderId;

/**
 * The providers the harness talks to in this run, built from their configurations.
 */
public interface ProviderRegistryPort {

  /**
   * Rebuilds a provider after its configuration or key was saved or removed, without a restart.
   * A turn that is running finishes on the provider it started with.
   *
   * @param provider id of the provider that changed
   */
  void reload(ProviderId provider);
}
