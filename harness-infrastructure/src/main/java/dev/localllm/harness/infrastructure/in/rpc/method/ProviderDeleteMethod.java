package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.dto.result.DeletedProviderResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.DeleteProviderUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcNotifier;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderDeleteParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcProviderMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code provider.delete}: removes a stored provider and its key, then sends
 * {@code provider.changed}. The provider of the conversation cannot be removed.
 */
@Component
public class ProviderDeleteMethod implements RpcMethod {

  private final DeleteProviderUseCase deleteProviderUseCase;
  private final RpcConnection connection;
  private final RpcNotifier notifier;
  private final RpcProviderMapper mapper;

  /**
   * Creates the method.
   *
   * @param deleteProviderUseCase removes the provider
   * @param connection provider of the conversation
   * @param notifier announces the change
   * @param mapper converts params and results
   */
  public ProviderDeleteMethod(DeleteProviderUseCase deleteProviderUseCase,
      RpcConnection connection, RpcNotifier notifier, RpcProviderMapper mapper) {
    this.deleteProviderUseCase = deleteProviderUseCase;
    this.connection = connection;
    this.notifier = notifier;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "provider.delete";
  }

  @Override
  public Object invoke(RpcParams params) {
    ProviderDeleteParams request = params.read(ProviderDeleteParams.class);
    ProviderId provider =
        mapper.toProviderId(RpcParams.required(request.provider(), "provider"));
    ProviderId active = connection.withState(SessionState::getProvider);
    DeletedProviderResult deleted =
        deleteProviderUseCase.execute(mapper.toDeleteCommand(provider, active));
    notifier.notify("provider.changed",
        mapper.toChangedParams(deleted.provider(), RpcProviderMapper.DELETED));
    return mapper.toDeleteResult(deleted);
  }
}
