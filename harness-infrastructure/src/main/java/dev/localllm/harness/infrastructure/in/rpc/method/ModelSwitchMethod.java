package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.RpcSessionSettings;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelSwitchParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code model.switch}: moves the current session to another model of the same provider. A model
 * that cannot think turns thinking off, one without tools turns the agent mode back to chat.
 */
@Component
public class ModelSwitchMethod implements RpcMethod {

  private final RpcSessionSettings settings;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param settings validates the model
   * @param connection conversation of the client
   * @param mapper converts results
   */
  public ModelSwitchMethod(
      RpcSessionSettings settings, RpcConnection connection, RpcMapper mapper) {
    this.settings = settings;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "model.switch";
  }

  @Override
  public Object invoke(RpcParams params) {
    String model = RpcParams.required(params.read(ModelSwitchParams.class).model(), "model");
    return connection.withIdleSession(name(), current -> {
      SessionState next = current.copy();
      settings.selectModel(next, model.strip());
      connection.replaceState(next);
      return mapper.toSessionStateDto(next);
    });
  }
}
