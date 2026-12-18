package dev.localllm.harness.application.port.in;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListProviderPresetsCriteria;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;

/**
 * Lists the presets a provider can be added from.
 */
public interface ListProviderPresetsQuery {

  /**
   * Returns the presets in the order they are offered.
   *
   * @param criteria kind filter
   * @return presets
   */
  List<ProviderPresetResult> execute(ListProviderPresetsCriteria criteria);
}
