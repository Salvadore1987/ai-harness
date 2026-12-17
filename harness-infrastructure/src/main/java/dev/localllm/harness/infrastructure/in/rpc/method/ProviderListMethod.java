package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.port.in.ListProvidersQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code provider.list}: providers with their availability; the provider of the conversation is
 * marked active.
 */
@Component
public class ProviderListMethod implements RpcMethod {

  private final ListProvidersQuery listProvidersQuery;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param listProvidersQuery providers
   * @param connection provider of the conversation
   * @param mapper converts results
   */
  public ProviderListMethod(
      ListProvidersQuery listProvidersQuery, RpcConnection connection, RpcMapper mapper) {
    this.listProvidersQuery = listProvidersQuery;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "provider.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    LlmProvider active = connection.withState(SessionState::getProvider);
    return mapper.toProviderListResult(
        listProvidersQuery.execute(mapper.toListProvidersCriteria(active)));
  }
}
