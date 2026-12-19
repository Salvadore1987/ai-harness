package dev.localllm.harness.application.fixture;

import java.util.ArrayList;
import java.util.List;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.out.ProviderRegistryPort;

/**
 * Records which providers were reloaded, in order.
 */
public final class RecordingProviderRegistryPort implements ProviderRegistryPort {

  private final List<ProviderId> reloaded = new ArrayList<>();

  @Override
  public void reload(ProviderId provider) {
    reloaded.add(provider);
  }

  /**
   * Returns the reloaded providers.
   *
   * @return ids in the order they were reloaded
   */
  public List<ProviderId> reloaded() {
    return List.copyOf(reloaded);
  }
}
