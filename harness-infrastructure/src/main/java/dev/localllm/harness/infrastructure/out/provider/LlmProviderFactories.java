package dev.localllm.harness.infrastructure.out.provider;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.port.out.LlmProviderFactory;

/**
 * The provider factories of the modules on the classpath, one per {@link ProviderKind}.
 */
@Component
public class LlmProviderFactories {

  private final Map<ProviderKind, LlmProviderFactory> byKind = new EnumMap<>(ProviderKind.class);

  /**
   * Creates the catalog.
   *
   * @param factories factories of every provider module
   * @throws IllegalStateException if two modules serve the same kind
   */
  public LlmProviderFactories(List<LlmProviderFactory> factories) {
    for (LlmProviderFactory factory : factories) {
      LlmProviderFactory previous = byKind.putIfAbsent(factory.kind(), factory);
      if (previous != null) {
        throw new IllegalStateException("Two provider modules serve kind " + factory.kind());
      }
    }
  }

  /**
   * Looks up the factory of a kind.
   *
   * @param kind protocol of the provider
   * @return the factory, empty if no module serves the kind
   */
  public Optional<LlmProviderFactory> find(ProviderKind kind) {
    return Optional.ofNullable(byKind.get(kind));
  }

  /**
   * Returns every factory.
   *
   * @return factories in the order of their kinds
   */
  public List<LlmProviderFactory> all() {
    return byKind.values().stream()
        .sorted(Comparator.comparing(LlmProviderFactory::kind))
        .toList();
  }
}
