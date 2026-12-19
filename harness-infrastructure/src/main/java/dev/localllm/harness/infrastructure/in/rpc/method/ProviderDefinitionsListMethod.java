package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListProviderDefinitionsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderKindParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcProviderMapper;

/**
 * {@code provider.definitions.list}: the provider configurations, with the end of the key only.
 */
@Component
public class ProviderDefinitionsListMethod implements RpcMethod {

  private final ListProviderDefinitionsQuery definitionsQuery;
  private final RpcProviderMapper mapper;

  /**
   * Creates the method.
   *
   * @param definitionsQuery lists the configurations
   * @param mapper converts params and results
   */
  public ProviderDefinitionsListMethod(
      ListProviderDefinitionsQuery definitionsQuery, RpcProviderMapper mapper) {
    this.definitionsQuery = definitionsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "provider.definitions.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    ProviderKindParams request = params.read(ProviderKindParams.class);
    return mapper.toDefinitionListResult(
        definitionsQuery.execute(mapper.toDefinitionsCriteria(request.kind())));
  }
}
