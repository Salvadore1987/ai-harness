package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.DescribeAgentsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.AgentDocParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcAgentMapper;

/**
 * {@code agent.doc}: one document about the agents of a project, written to a file on request.
 */
@Component
public class AgentDocMethod implements RpcMethod {

  private final DescribeAgentsQuery describeAgentsQuery;
  private final RpcAgentMapper mapper;

  /**
   * Creates the method.
   *
   * @param describeAgentsQuery describes the agents
   * @param mapper converts params and results
   */
  public AgentDocMethod(DescribeAgentsQuery describeAgentsQuery, RpcAgentMapper mapper) {
    this.describeAgentsQuery = describeAgentsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "agent.doc";
  }

  @Override
  public Object invoke(RpcParams params) {
    AgentDocParams request = params.read(AgentDocParams.class);
    return mapper.toExportResult(describeAgentsQuery.execute(
        mapper.toDescribeCriteria(RpcParams.directory(request.cwd()), request.path())));
  }
}
