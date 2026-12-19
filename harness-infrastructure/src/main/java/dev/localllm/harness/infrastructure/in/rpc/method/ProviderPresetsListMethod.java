package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListProviderPresetsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderKindParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcProviderMapper;

/**
 * {@code provider.presets.list}: the presets a provider can be created from.
 */
@Component
public class ProviderPresetsListMethod implements RpcMethod {

  private final ListProviderPresetsQuery presetsQuery;
  private final RpcProviderMapper mapper;

  /**
   * Creates the method.
   *
   * @param presetsQuery lists the presets
   * @param mapper converts params and results
   */
  public ProviderPresetsListMethod(ListProviderPresetsQuery presetsQuery,
      RpcProviderMapper mapper) {
    this.presetsQuery = presetsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "provider.presets.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    ProviderKindParams request = params.read(ProviderKindParams.class);
    return mapper.toPresetListResult(
        presetsQuery.execute(mapper.toPresetsCriteria(request.kind())));
  }
}
