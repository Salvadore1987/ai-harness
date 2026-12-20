package dev.localllm.harness.adapter.claudecode.protocol;

import java.time.Duration;

import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Writes the stdin lines of Claude Code and its MCP configuration.
 */
@Component
public class StreamJsonWriter {

  /**
   * How long claude waits for a tool. Without it claude gives up after 60 seconds, which is less
   * than a long command takes or a user thinks over a question (ADR-015).
   */
  private static final Duration TOOL_TIMEOUT = Duration.ofHours(1);

  private final JsonMapper json = JsonMapper.builder().build();

  /**
   * A user message.
   *
   * @param text message text, sent as it is; a slash command such as {@code /compact} runs in
   *     Claude Code
   * @return one JSON line
   */
  public String userMessage(String text) {
    ObjectNode line = json.createObjectNode().put("type", "user");
    line.putObject("message").put("role", "user").put("content", text);
    return json.writeValueAsString(line);
  }

  /**
   * A control request without parameters, such as {@code mcp_status} or {@code interrupt}.
   *
   * @param requestId id the response echoes
   * @param subtype kind of the request
   * @return one JSON line
   */
  public String controlRequest(String requestId, String subtype) {
    ObjectNode line = json.createObjectNode()
        .put("type", "control_request")
        .put("request_id", requestId);
    line.putObject("request").put("subtype", subtype);
    return json.writeValueAsString(line);
  }

  /**
   * The configuration file of the MCP server {@code harness} for {@code --mcp-config}.
   *
   * @param name server name
   * @param url endpoint of the server
   * @param token bearer token
   * @return file content
   */
  public String mcpConfig(String name, String url, String token) {
    ObjectNode config = json.createObjectNode();
    ObjectNode server = config.putObject("mcpServers").putObject(name)
        .put("type", "http")
        .put("url", url)
        .put("timeout", TOOL_TIMEOUT.toMillis());
    server.putObject("headers").put("Authorization", "Bearer " + token);
    return json.writeValueAsString(config);
  }
}
