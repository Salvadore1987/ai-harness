package dev.localllm.harness.application.service;

import java.util.List;

import dev.localllm.harness.application.dto.query.ListProviderPresetsCriteria;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.mapper.ProviderConfigurationMapper;
import dev.localllm.harness.application.port.in.ListProviderPresetsQuery;
import dev.localllm.harness.application.port.out.ProviderPresetPort;

/**
 * Lists the presets in the order the catalog offers them.
 */
public class ListProviderPresetsQueryService implements ListProviderPresetsQuery {

  private final ProviderPresetPort presetPort;
  private final ProviderConfigurationMapper mapper;

  /**
   * Creates the service.
   *
   * @param presetPort catalog of the presets
   * @param mapper describes the presets
   */
  public ListProviderPresetsQueryService(
      ProviderPresetPort presetPort, ProviderConfigurationMapper mapper) {
    this.presetPort = presetPort;
    this.mapper = mapper;
  }

  @Override
  public List<ProviderPresetResult> execute(ListProviderPresetsCriteria criteria) {
    return mapper.toPresetResults(presetPort.findAll().stream()
        .filter(preset -> criteria.kind() == null || preset.kind() == criteria.kind())
        .toList());
  }
}
