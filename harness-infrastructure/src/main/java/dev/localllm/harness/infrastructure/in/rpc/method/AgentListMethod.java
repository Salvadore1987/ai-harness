package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListAgentsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.SessionDirectoryParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.list}: the agents of a project and the global ones.
 */
@Component
public class AgentListMethod implements RpcMethod {

  private final ListAgentsQuery listAgentsQuery;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param listAgentsQuery reads the agents
   * @param mapper converts params and results
   */
  public AgentListMethod(ListAgentsQuery listAgentsQuery, RpcAgentMapper mapper) {
    this.listAgentsQuery = listAgentsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    return mapper.toListResult(listAgentsQuery.execute(mapper.toListCriteria(
        RpcParams.directory(params.read(SessionDirectoryParams.class).cwd()))));
  }
}
