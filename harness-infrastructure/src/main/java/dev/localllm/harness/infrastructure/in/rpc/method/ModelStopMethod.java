package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ModelNotRunningException;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.StopModelUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.ModelStopParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code model.stop}: unloads a model from Ollama by name or process id. Other providers load
 * nothing locally, so no model matches for them.
 */
@Component
public class ModelStopMethod implements RpcMethod {

  private final StopModelUseCase stopModelUseCase;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param stopModelUseCase unloads the model
   * @param connection provider of the conversation
   * @param mapper converts params and results
   */
  public ModelStopMethod(
      StopModelUseCase stopModelUseCase, RpcConnection connection, RpcMapper mapper) {
    this.stopModelUseCase = stopModelUseCase;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "model.stop";
  }

  @Override
  public Object invoke(RpcParams params) {
    String target =
        RpcParams.required(params.read(ModelStopParams.class).target(), "target").strip();
    if (!ProviderId.OLLAMA.equals(connection.withState(SessionState::getProvider))) {
      throw new ModelNotRunningException(target);
    }
    return mapper.toStoppedModelDto(stopModelUseCase.execute(mapper.toStopModelCommand(target)));
  }
}
