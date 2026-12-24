package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.SaveAgentUseCase;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentSaveParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.save}: writes an agent, also one with problems; refused if its file changed since
 * the editor opened it.
 */
@Component
public class AgentSaveMethod implements RpcMethod {

  private final SaveAgentUseCase saveAgentUseCase;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param saveAgentUseCase writes the file
   * @param mapper converts params and results
   */
  public AgentSaveMethod(SaveAgentUseCase saveAgentUseCase, RpcAgentMapper mapper) {
    this.saveAgentUseCase = saveAgentUseCase;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.save";
  }

  @Override
  public Object invoke(RpcParams params) {
    AgentSaveParams request = params.read(AgentSaveParams.class);
    return mapper.toSavedResult(saveAgentUseCase.execute(mapper.toSaveCommand(
        mapper.toDefinition(RpcParams.required(request.definition(), "definition")),
        mapper.toScope(request.scope()),
        RpcParams.directory(request.cwd()), request.revision())));
  }
}
