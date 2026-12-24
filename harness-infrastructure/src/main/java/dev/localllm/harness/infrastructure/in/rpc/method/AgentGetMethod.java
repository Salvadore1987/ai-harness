package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.GetAgentQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentReferenceParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.get}: an agent with its problems, its revision and the workflows that name it.
 */
@Component
public class AgentGetMethod implements RpcMethod {

  private final GetAgentQuery getAgentQuery;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param getAgentQuery reads the agent
   * @param mapper converts params and results
   */
  public AgentGetMethod(GetAgentQuery getAgentQuery, RpcAgentMapper mapper) {
    this.getAgentQuery = getAgentQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.get";
  }

  @Override
  public Object invoke(RpcParams params) {
    AgentReferenceParams request = params.read(AgentReferenceParams.class);
    return mapper.toAgentDto(getAgentQuery.execute(mapper.toGetCriteria(
        RpcParams.required(request.name(), "name"), mapper.toOptionalScope(request.scope()),
        RpcParams.directory(request.cwd()))));
  }
}
