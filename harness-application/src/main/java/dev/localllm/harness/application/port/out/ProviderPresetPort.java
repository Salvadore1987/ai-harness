package dev.localllm.harness.application.port.out;

import java.util.List;
import java.util.Optional;

import dev.localllm.harness.application.model.ProviderPreset;

/**
 * Catalog of the provider presets the harness is built with.
 */
public interface ProviderPresetPort {

  /**
   * Returns every preset.
   *
   * @return presets in the order they are offered to the user
   */
  List<ProviderPreset> findAll();

  /**
   * Looks up one preset.
   *
   * @param id id of the preset
   * @return the preset, empty if there is none with this id
   */
  default Optional<ProviderPreset> find(String id) {
    return findAll().stream().filter(preset -> preset.id().equals(id)).findFirst();
  }
}
