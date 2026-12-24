package dev.localllm.harness.infrastructure.out.mcpserver.mapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Context;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import org.mapstruct.ObjectFactory;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;

import dev.localllm.harness.application.model.ToolCall;
import dev.localllm.harness.application.model.ToolResult;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.port.in.RunSubAgentUseCase;

/**
 * Describes harness tools as MCP tools and converts the calls and results between the two.
 */
@Mapper
public interface HarnessMcpMapper {

  /** Key of the {@code tool_use} id Claude Code puts into {@code _meta} of a call. */
  String TOOL_USE_ID = "claudecode/toolUseId";

  /**
   * Describes a harness tool under its own name with its JSON Schema.
   *
   * @param tool the tool
   * @param json reads the schema
   * @return MCP tool
   */
  @Mapping(target = "name", ignore = true)
  @Mapping(target = "inputSchema", ignore = true)
  @Mapping(target = "title", ignore = true)
  @Mapping(target = "outputSchema", ignore = true)
  @Mapping(target = "annotations", source = "tool")
  @Mapping(target = "meta", ignore = true)
  @Mapping(target = "icons", ignore = true)
  McpSchema.Tool toTool(ToolSpec tool, @Context McpJsonMapper json);

  /**
   * Marks {@code agent_run} as read-only: Claude Code runs the calls of one answer at the same
   * time only with that mark (ADR-016). It gives no rights, every call of an agent is checked.
   *
   * @param tool the tool
   * @return the mark, {@code null} for other tools
   */
  default McpSchema.@Nullable ToolAnnotations toAnnotations(ToolSpec tool) {
    return tool.source() == ToolSource.BUILTIN
        && RunSubAgentUseCase.TOOL_NAME.equals(tool.name())
        ? McpSchema.ToolAnnotations.builder().readOnlyHint(true).build() : null;
  }

  /**
   * Describes harness tools.
   *
   * @param tools the tools
   * @param json reads the schemas
   * @return MCP tools in the same order
   */
  List<McpSchema.Tool> toTools(List<ToolSpec> tools, @Context McpJsonMapper json);

  /**
   * Builds the harness call of an MCP call; the id is the {@code tool_use} id of the engine when
   * it sends one, so that the call matches the engine events.
   *
   * @param request MCP call
   * @param json writes the arguments
   * @return harness call
   */
  @Mapping(target = "id", expression = "java(callId(request.meta()))")
  @Mapping(target = "name", source = "name")
  @Mapping(target = "argumentsJson", source = "arguments", qualifiedByName = "argumentsJson")
  ToolCall toToolCall(McpSchema.CallToolRequest request, @Context McpJsonMapper json);

  /**
   * Returns the output of a harness call as one text block.
   *
   * @param result outcome of the call
   * @return MCP result
   */
  @Mapping(target = "content", source = "output")
  @Mapping(target = "isError", source = "error")
  @Mapping(target = "structuredContent", ignore = true)
  @Mapping(target = "textContent", ignore = true)
  @Mapping(target = "meta", ignore = true)
  McpSchema.CallToolResult toCallToolResult(ToolResult result);

  /**
   * Starts an MCP tool with the name and the JSON Schema of a harness tool.
   *
   * @param tool the tool
   * @param json reads the schema
   * @return builder of the MCP tool
   */
  @ObjectFactory
  default McpSchema.Tool.Builder toolBuilder(ToolSpec tool, @Context McpJsonMapper json) {
    return McpSchema.Tool.builder(tool.name(), json, tool.inputSchema());
  }

  /**
   * Writes the arguments of a call; a call without arguments gets an empty object.
   *
   * @param arguments arguments, {@code null} if none
   * @param json JSON writer
   * @return arguments as JSON
   */
  @Named("argumentsJson")
  default String toArgumentsJson(@Nullable Map<String, Object> arguments,
      @Context McpJsonMapper json) {
    try {
      return json.writeValueAsString(arguments == null ? Map.of() : arguments);
    } catch (IOException e) {
      throw new UncheckedIOException("Arguments of a tool call cannot be written", e);
    }
  }

  /**
   * Wraps the output in a text block.
   *
   * @param output tool output
   * @return content of the result
   */
  default List<McpSchema.Content> toContent(String output) {
    return List.of(McpSchema.TextContent.builder(output).build());
  }

  /**
   * Id of a call: the {@code tool_use} id of the engine, otherwise a new one.
   *
   * @param meta {@code _meta} of the call, {@code null} if none
   * @return call id
   */
  @Named("callId")
  default String callId(@Nullable Map<String, Object> meta) {
    Object id = meta == null ? null : meta.get(TOOL_USE_ID);
    return id instanceof String text && !text.isBlank() ? text : ToolCall.newId();
  }
}
