package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.StartSessionUseCase;
import dev.localllm.harness.application.port.in.SwitchProviderUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcSessionSettings;
import dev.localllm.harness.infrastructure.in.rpc.dto.ProviderSwitchParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code provider.switch}: moves to another provider and its default model and starts a new
 * session in the same directory. The active provider is left as it is, without a new session.
 */
@Component
public class ProviderSwitchMethod implements RpcMethod {

  private final SwitchProviderUseCase switchProviderUseCase;
  private final StartSessionUseCase startSessionUseCase;
  private final RpcSessionSettings settings;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param switchProviderUseCase checks the provider
   * @param startSessionUseCase issues the new session id
   * @param settings validates the default model
   * @param connection conversation of the client
   * @param mapper converts params and results
   */
  public ProviderSwitchMethod(
      SwitchProviderUseCase switchProviderUseCase,
      StartSessionUseCase startSessionUseCase,
      RpcSessionSettings settings,
      RpcConnection connection,
      RpcMapper mapper) {
    this.switchProviderUseCase = switchProviderUseCase;
    this.startSessionUseCase = startSessionUseCase;
    this.settings = settings;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "provider.switch";
  }

  @Override
  public Object invoke(RpcParams params) {
    ProviderId requested = mapper.toProvider(
        RpcParams.required(params.read(ProviderSwitchParams.class).provider(), "provider"));
    return connection.withIdleSession(name(), current -> {
      if (requested.equals(current.getProvider())) {
        return mapper.toSessionStateDto(current);
      }
      SessionState next = current.copy();
      next.applyProvider(switchProviderUseCase.execute(mapper.toSwitchProviderCommand(requested)));
      settings.selectModel(next, next.getModel());
      settings.resetMode(next);
      next.startNew(startSessionUseCase.execute(mapper.toStartSessionCommand(next)).sessionId());
      connection.replaceState(next);
      return mapper.toSessionStateDto(next);
    });
  }
}
