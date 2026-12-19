package dev.localllm.harness.infrastructure.out.provider;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.port.out.ProviderPresetPort;

/**
 * The presets the provider modules are built with.
 */
@Component
public class ModuleProviderPresetAdapter implements ProviderPresetPort {

  private final LlmProviderFactories factories;

  /**
   * Creates the adapter.
   *
   * @param factories factories of the provider modules
   */
  public ModuleProviderPresetAdapter(LlmProviderFactories factories) {
    this.factories = factories;
  }

  /**
   * Returns the presets of every module.
   *
   * @return presets grouped by kind, each module's in its own order
   */
  @Override
  public List<ProviderPreset> findAll() {
    return factories.all().stream()
        .flatMap(factory -> factory.presets().stream())
        .toList();
  }
}
