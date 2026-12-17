package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcSessionSettings;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModeSetParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionMode;

/**
 * {@code mode.set}: chat or agent for the next turns; the agent mode needs a model with tools.
 */
@Component
public class ModeSetMethod implements RpcMethod {

  private final RpcSessionSettings settings;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param settings checks the mode against the model
   * @param connection conversation of the client
   * @param mapper converts params and results
   */
  public ModeSetMethod(RpcSessionSettings settings, RpcConnection connection, RpcMapper mapper) {
    this.settings = settings;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "mode.set";
  }

  @Override
  public Object invoke(RpcParams params) {
    SessionMode mode =
        mapper.toMode(RpcParams.required(params.read(ModeSetParams.class).mode(), "mode"));
    return connection.withIdleSession(name(), current -> {
      settings.selectMode(current, mode);
      return mapper.toSessionStateDto(current);
    });
  }
}
