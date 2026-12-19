package dev.localllm.harness.adapter.claudecode.protocol;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.JsonNodeFactory;

import dev.localllm.harness.adapter.claudecode.dto.McpStatusDto;
import dev.localllm.harness.adapter.claudecode.dto.ResultEventDto;

/**
 * Reads the stdout lines of Claude Code. The order of the keys is not guaranteed, and lines the
 * harness does not need, including unknown types and lines that are not JSON, are
 * {@link StreamEvent.Ignored}.
 */
@Component
public class StreamJsonReader {

  private static final String TYPE = "type";
  private static final String SUBTYPE = "subtype";

  private final JsonMapper json = JsonMapper.builder().build();

  /**
   * Reads one line.
   *
   * @param line a line of stdout
   * @return the event
   */
  public StreamEvent read(String line) {
    JsonNode node;
    try {
      node = json.readTree(line);
    } catch (JacksonException e) {
      return new StreamEvent.Ignored("");
    }
    String type = node.path(TYPE).asString("");
    return switch (type) {
      case "system" -> system(node);
      case "stream_event" -> streamEvent(node.path("event"));
      case "result" -> new StreamEvent.Result(json.treeToValue(node, ResultEventDto.class));
      case "control_response" -> controlResponse(node.path("response"));
      default -> new StreamEvent.Ignored(type);
    };
  }

  /**
   * Reads the answer to {@code mcp_status}.
   *
   * @param response the control response
   * @return server states
   */
  public McpStatusDto mcpStatus(StreamEvent.ControlResponse response) {
    return json.treeToValue(response.response(), McpStatusDto.class);
  }

  private static StreamEvent system(JsonNode node) {
    String subtype = node.path(SUBTYPE).asString("");
    return switch (subtype) {
      case "init" -> new StreamEvent.SessionInit(node.path("session_id").asString(""));
      case "api_retry" -> new StreamEvent.ApiRetry(node.path("attempt").asInt(0),
          node.path("max_retries").asInt(0), textOrNull(node.path("error")));
      case "compact_boundary" -> new StreamEvent.CompactBoundary(
          node.path("compact_metadata").path("pre_tokens").asInt(0),
          node.path("compact_metadata").path("post_tokens").asInt(0));
      default -> new StreamEvent.Ignored("system/" + subtype);
    };
  }

  private static StreamEvent streamEvent(JsonNode event) {
    String type = event.path(TYPE).asString("");
    if ("message_start".equals(type)) {
      return new StreamEvent.MessageStart();
    }
    if ("content_block_delta".equals(type)) {
      JsonNode delta = event.path("delta");
      String deltaType = delta.path(TYPE).asString("");
      if ("text_delta".equals(deltaType)) {
        return new StreamEvent.TextDelta(delta.path("text").asString(""));
      }
      if ("thinking_delta".equals(deltaType)) {
        return new StreamEvent.ThinkingDelta(delta.path("thinking").asString(""));
      }
    }
    return new StreamEvent.Ignored("stream_event/" + type);
  }

  private static StreamEvent controlResponse(JsonNode response) {
    JsonNode answer = response.path("response");
    return new StreamEvent.ControlResponse(
        response.path("request_id").asString(""),
        "success".equals(response.path(SUBTYPE).asString("")),
        textOrNull(response.path("error")),
        answer.isObject() ? answer : JsonNodeFactory.instance.objectNode());
  }

  private static @Nullable String textOrNull(JsonNode node) {
    return node.isString() ? node.asString() : null;
  }
}
