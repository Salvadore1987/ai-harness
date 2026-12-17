package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.port.in.ListModelsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.PrefixParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code model.list}: models of the provider of the conversation.
 */
@Component
public class ModelListMethod implements RpcMethod {

  private final ListModelsQuery listModelsQuery;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param listModelsQuery models of a provider
   * @param connection provider of the conversation
   * @param mapper converts params and results
   */
  public ModelListMethod(
      ListModelsQuery listModelsQuery, RpcConnection connection, RpcMapper mapper) {
    this.listModelsQuery = listModelsQuery;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "model.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    String prefix = params.read(PrefixParams.class).prefix();
    LlmProvider provider = connection.withState(SessionState::getProvider);
    return mapper.toModelListResult(listModelsQuery.execute(
        mapper.toListModelsCriteria(provider, prefix == null ? "" : prefix)));
  }
}
