package dev.localllm.harness.infrastructure.out.routing;

import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * Creates the providers the {@link LlmProviderRegistry} serves.
 */
public interface ProviderInstanceLoader {

  /**
   * Creates every provider that can be created; one that cannot is left out.
   *
   * @return new providers with distinct ids
   */
  List<LlmProviderAdapters> loadAll();

  /**
   * Creates one provider as it is configured now.
   *
   * @param provider id of the provider
   * @return a new provider; empty if it is no longer configured or cannot be created
   */
  Optional<LlmProviderAdapters> load(ProviderId provider);
}
