package dev.localllm.harness.adapter.openai.mapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.openai.core.JsonValue;
import com.openai.models.FunctionDefinition;
import com.openai.models.FunctionParameters;
import com.openai.models.chat.completions.ChatCompletionFunctionTool;
import com.openai.models.chat.completions.ChatCompletionTool;
import org.mapstruct.Mapper;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ToolSpec;

/**
 * Converts the tools offered to the model into Chat Completions function tools.
 *
 * <p>Strict mode is not requested: it is OpenAI-only and limits the JSON Schema, so the adapter
 * checks the arguments against the schema itself.
 */
@Mapper
public interface ToolSpecOpenAiMapper {

  /**
   * Converts the tools, keeping their order.
   *
   * @param tools core tool descriptions
   * @return tool definitions
   */
  List<ChatCompletionTool> toTools(List<ToolSpec> tools);

  /**
   * Converts one tool.
   *
   * @param tool core tool description with its JSON Schema
   * @return function tool
   */
  default ChatCompletionTool toTool(ToolSpec tool) {
    return ChatCompletionTool.ofFunction(ChatCompletionFunctionTool.builder()
        .function(FunctionDefinition.builder()
            .name(tool.name())
            .description(tool.description())
            .parameters(toParameters(tool.inputSchema()))
            .build())
        .build());
  }

  /**
   * Converts a JSON Schema of an object into the SDK parameters type.
   *
   * @param schema JSON Schema text
   * @return the schema as it is; an object without properties if the text is not a JSON object
   */
  default FunctionParameters toParameters(String schema) {
    Map<String, JsonValue> fields = new LinkedHashMap<>();
    readSchema(schema).forEach(
        (key, value) -> fields.put(String.valueOf(key), JsonValue.from(value)));
    if (fields.isEmpty()) {
      fields.put("type", JsonValue.from("object"));
      fields.put("properties", JsonValue.from(Map.of()));
    }
    return FunctionParameters.builder().additionalProperties(fields).build();
  }

  private static Map<?, ?> readSchema(String schema) {
    try {
      return JsonMapper.shared().readValue(schema, Object.class) instanceof Map<?, ?> object
          ? object : Map.of();
    } catch (JacksonException e) {
      // An unreadable schema is sent as an object without properties.
      return Map.of();
    }
  }
}
