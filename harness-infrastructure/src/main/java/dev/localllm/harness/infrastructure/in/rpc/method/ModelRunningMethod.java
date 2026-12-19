package dev.localllm.harness.infrastructure.in.rpc.method;

import java.util.List;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.port.in.ListRunningModelsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcConnection;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.PrefixParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

/**
 * {@code model.running}: models loaded into memory by Ollama. Other providers run models on their
 * side, so the list is empty for them.
 */
@Component
public class ModelRunningMethod implements RpcMethod {

  private final ListRunningModelsQuery listRunningModelsQuery;
  private final RpcConnection connection;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param listRunningModelsQuery loaded models
   * @param connection provider of the conversation
   * @param mapper converts params and results
   */
  public ModelRunningMethod(
      ListRunningModelsQuery listRunningModelsQuery, RpcConnection connection, RpcMapper mapper) {
    this.listRunningModelsQuery = listRunningModelsQuery;
    this.connection = connection;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "model.running";
  }

  @Override
  public Object invoke(RpcParams params) {
    String prefix = params.read(PrefixParams.class).prefix();
    if (!ProviderId.OLLAMA.equals(connection.withState(SessionState::getProvider))) {
      return mapper.toRunningModelListResult(List.of());
    }
    return mapper.toRunningModelListResult(listRunningModelsQuery.execute(
        mapper.toListRunningModelsCriteria(prefix == null ? "" : prefix)));
  }
}
