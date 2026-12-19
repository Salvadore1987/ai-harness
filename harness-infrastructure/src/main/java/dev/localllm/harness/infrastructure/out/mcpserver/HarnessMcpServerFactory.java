package dev.localllm.harness.infrastructure.out.mcpserver;

import java.util.List;

import org.springframework.stereotype.Component;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.out.ToolServer;
import dev.localllm.harness.application.port.out.ToolServerPort;
import dev.localllm.harness.infrastructure.out.mcpserver.mapper.HarnessMcpMapper;

/**
 * Starts the MCP server {@code harness} for an engine process.
 */
@Component
public class HarnessMcpServerFactory implements ToolServerPort {

  private final HarnessMcpMapper mapper;
  private final McpJsonMapper json;

  /**
   * Creates the factory; the protocol JSON has its own mapper, so it does not change with the
   * other JSON formats of the harness.
   *
   * @param mapper converts tools, calls and results
   */
  public HarnessMcpServerFactory(HarnessMcpMapper mapper) {
    this.mapper = mapper;
    this.json = new JacksonMcpJsonMapper(JsonMapper.builder().build());
  }

  @Override
  public ToolServer start(List<ToolSpec> tools) {
    return HarnessMcpServer.start(tools, mapper, json);
  }
}
