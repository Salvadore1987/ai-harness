package dev.localllm.harness.application.service;

import dev.localllm.harness.application.dto.command.SwitchModelCommand;
import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.exception.ModelNotFoundException;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.port.in.SwitchModelUseCase;
import dev.localllm.harness.application.port.out.ModelCatalogPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;

/**
 * Checks that a model is installed before the session switches to it.
 */
public class SwitchModelService implements SwitchModelUseCase {

  private final ModelCatalogPort modelCatalogPort;
  private final ProviderCatalogPort providerCatalogPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param modelCatalogPort installed models
   * @param providerCatalogPort tells the kind of the provider for the error message
   * @param mapper converts model metadata into the result
   */
  public SwitchModelService(
      ModelCatalogPort modelCatalogPort, ProviderCatalogPort providerCatalogPort,
      TurnApplicationMapper mapper) {
    this.modelCatalogPort = modelCatalogPort;
    this.providerCatalogPort = providerCatalogPort;
    this.mapper = mapper;
  }

  @Override
  public ModelSummaryResult execute(SwitchModelCommand command) {
    return modelCatalogPort.findModel(command.provider(), command.model())
        .map(mapper::toModelSummary)
        .orElseThrow(() -> new ModelNotFoundException(command.provider(),
            providerCatalogPort.find(command.provider()).map(ProviderInfo::kind).orElse(null),
            command.model()));
  }
}
