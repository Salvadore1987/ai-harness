package dev.localllm.harness.infrastructure.out.routing;

import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * The provider adapters of the provider modules on the classpath, one per provider.
 */
@Component
public class LlmProviderRegistry {

  private final Map<ProviderId, LlmProviderAdapters> adapters = new LinkedHashMap<>();

  /**
   * Creates the registry.
   *
   * @param providerAdapters adapters of every provider module
   * @throws IllegalStateException if two modules serve the same provider
   */
  public LlmProviderRegistry(List<LlmProviderAdapters> providerAdapters) {
    List<LlmProviderAdapters> ordered = providerAdapters.stream()
        .sorted(Comparator.comparing(LlmProviderAdapters::kind)
            .thenComparing(provider -> provider.provider().value()))
        .toList();
    for (LlmProviderAdapters provider : ordered) {
      LlmProviderAdapters previous = adapters.putIfAbsent(provider.provider(), provider);
      if (previous != null) {
        throw new IllegalStateException("Two adapters serve provider " + provider.provider());
      }
    }
  }

  /**
   * Returns the adapters of a provider that can be used.
   *
   * @param provider requested provider
   * @return its adapters
   * @throws ProviderUnavailableException if no module serves the provider or it is unavailable
   */
  public LlmProviderAdapters available(ProviderId provider) {
    LlmProviderAdapters found = adapters.get(provider);
    if (found == null) {
      throw new ProviderUnavailableException(provider, null);
    }
    if (!found.isAvailable()) {
      throw new ProviderUnavailableException(provider, found.kind());
    }
    return found;
  }

  /**
   * Returns the adapters of every provider, available or not.
   *
   * @return adapters ordered by kind, then by id
   */
  public Collection<LlmProviderAdapters> all() {
    return adapters.values();
  }
}
