package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.DeleteAgentUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentDeletedResult;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.delete}: deletes the file of an agent.
 */
@Component
public class AgentDeleteMethod implements RpcMethod {

  private final DeleteAgentUseCase deleteAgentUseCase;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param deleteAgentUseCase deletes the file
   * @param mapper converts params and results
   */
  public AgentDeleteMethod(DeleteAgentUseCase deleteAgentUseCase, RpcAgentMapper mapper) {
    this.deleteAgentUseCase = deleteAgentUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.delete";
  }

  @Override
  public Object invoke(RpcParams params) {
    AgentReferenceParams request = params.read(AgentReferenceParams.class);
    return new AgentDeletedResult(deleteAgentUseCase.execute(mapper.toDeleteCommand(
        RpcParams.required(request.name(), "name"),
        mapper.toScope(request.scope()),
        RpcParams.directory(request.cwd()))));
  }
}
