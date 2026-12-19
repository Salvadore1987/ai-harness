package dev.localllm.harness.infrastructure.out.routing;

import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.ProviderRegistryPort;

/**
 * The providers of this run, one per id: created on first use and replaced when a provider is
 * saved or removed, without a restart.
 *
 * <p>Calls run on the provider they started with: a provider replaced during a turn finishes the
 * turn and is closed after it, while the following calls go to its replacement.
 */
@Component
public class LlmProviderRegistry implements ProviderRegistryPort {

  private static final Comparator<ProviderInstance> BY_KIND_THEN_ID =
      Comparator.comparing((ProviderInstance instance) -> instance.adapters().kind())
          .thenComparing(instance -> instance.adapters().provider().value());

  private final ProviderInstanceLoader loader;
  private final Object lock = new Object();
  private volatile @Nullable Map<ProviderId, ProviderInstance> instances;

  /**
   * Creates the registry; no provider is created yet.
   *
   * @param loader creates the providers
   */
  public LlmProviderRegistry(ProviderInstanceLoader loader) {
    this.loader = loader;
  }

  /**
   * Creates a registry of fixed providers, for tests and tools that build the providers
   * themselves; {@link #reload} keeps them as they are.
   *
   * @param providers the providers
   * @return the registry
   * @throws IllegalStateException if two providers have the same id
   */
  public static LlmProviderRegistry of(List<? extends LlmProviderAdapters> providers) {
    List<LlmProviderAdapters> fixed = List.copyOf(providers);
    LlmProviderRegistry registry = new LlmProviderRegistry(new FixedLoader(fixed));
    registry.instances();
    return registry;
  }

  /**
   * Runs a call on a provider that can be used.
   *
   * @param provider requested provider
   * @param call what to do with its adapters
   * @param <T> result of the call
   * @return the result
   * @throws ProviderUnavailableException if the provider is not configured or is unavailable
   */
  public <T> T withAvailable(ProviderId provider, Function<LlmProviderAdapters, T> call) {
    while (true) {
      ProviderInstance instance = instances().get(provider);
      if (instance == null) {
        throw new ProviderUnavailableException(provider, null);
      }
      LlmProviderAdapters adapters = instance.adapters();
      if (!adapters.isAvailable()) {
        throw new ProviderUnavailableException(provider, adapters.kind());
      }
      if (instance.acquire()) {
        try {
          return call.apply(adapters);
        } finally {
          instance.release();
        }
      }
    }
  }

  /**
   * Returns the adapters of every provider, available or not.
   *
   * @return adapters ordered by kind, then by id
   */
  public Collection<LlmProviderAdapters> all() {
    return instances().values().stream().map(ProviderInstance::adapters).toList();
  }

  @Override
  public void reload(ProviderId provider) {
    if (instances == null) {
      // Nothing created yet: the first use reads the configuration as it is now.
      return;
    }
    Optional<LlmProviderAdapters> created = loader.load(provider);
    ProviderInstance replaced;
    synchronized (lock) {
      Map<ProviderId, ProviderInstance> current = instances();
      replaced = current.get(provider);
      // Adapters compare by identity: the loader returned the provider the registry has.
      if (replaced != null && created.isPresent() && created.get().equals(replaced.adapters())) {
        return;
      }
      Map<ProviderId, ProviderInstance> next = new LinkedHashMap<>(current);
      if (created.isPresent()) {
        next.put(provider, new ProviderInstance(created.get()));
      } else {
        next.remove(provider);
      }
      instances = ordered(next.values());
    }
    if (replaced != null) {
      replaced.retire();
    }
  }

  private Map<ProviderId, ProviderInstance> instances() {
    Map<ProviderId, ProviderInstance> loaded = instances;
    if (loaded != null) {
      return loaded;
    }
    synchronized (lock) {
      Map<ProviderId, ProviderInstance> current = instances;
      if (current == null) {
        Map<ProviderId, ProviderInstance> byId = new LinkedHashMap<>();
        for (LlmProviderAdapters adapters : loader.loadAll()) {
          if (byId.putIfAbsent(adapters.provider(), new ProviderInstance(adapters)) != null) {
            throw new IllegalStateException("Two providers have id " + adapters.provider());
          }
        }
        current = ordered(byId.values());
        instances = current;
      }
      return current;
    }
  }

  private static Map<ProviderId, ProviderInstance> ordered(Collection<ProviderInstance> values) {
    Map<ProviderId, ProviderInstance> ordered = new LinkedHashMap<>();
    values.stream().sorted(BY_KIND_THEN_ID)
        .forEach(instance -> ordered.put(instance.adapters().provider(), instance));
    return Collections.unmodifiableMap(ordered);
  }

  private record FixedLoader(List<LlmProviderAdapters> providers)
      implements ProviderInstanceLoader {

    @Override
    public List<LlmProviderAdapters> loadAll() {
      return providers;
    }

    /** Returns the same provider, which the registry then keeps. */
    @Override
    public Optional<LlmProviderAdapters> load(ProviderId provider) {
      return providers.stream()
          .filter(adapters -> adapters.provider().equals(provider))
          .findFirst();
    }
  }
}
