package dev.localllm.harness.infrastructure.in.rpc.method;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.in.ListToolsQuery;
import dev.localllm.harness.infrastructure.in.rpc.RpcMethod;
import dev.localllm.harness.infrastructure.in.rpc.RpcParams;
import dev.localllm.harness.infrastructure.in.rpc.dto.PrefixParams;
import dev.localllm.harness.infrastructure.in.rpc.mapper.RpcMapper;

/**
 * {@code tools.list}: tools the agent may call, built-in and from MCP servers.
 */
@Component
public class ToolsListMethod implements RpcMethod {

  private final ListToolsQuery listToolsQuery;
  private final RpcMapper mapper;

  /**
   * Creates the method.
   *
   * @param listToolsQuery available tools
   * @param mapper converts params and results
   */
  public ToolsListMethod(ListToolsQuery listToolsQuery, RpcMapper mapper) {
    this.listToolsQuery = listToolsQuery;
    this.mapper = mapper;
  }

  @Override
  public String name() {
    return "tools.list";
  }

  @Override
  public Object invoke(RpcParams params) {
    String prefix = params.read(PrefixParams.class).prefix();
    return mapper.toToolListResult(
        listToolsQuery.execute(mapper.toListToolsCriteria(prefix == null ? "" : prefix)));
  }
}
