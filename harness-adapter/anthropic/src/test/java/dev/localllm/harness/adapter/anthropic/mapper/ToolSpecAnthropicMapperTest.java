package dev.localllm.harness.adapter.anthropic.mapper;

import java.util.List;
import java.util.Map;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;

import static org.assertj.core.api.Assertions.assertThat;

class ToolSpecAnthropicMapperTest {

  private final ToolSpecAnthropicMapper mapper = Mappers.getMapper(ToolSpecAnthropicMapper.class);

  @Test
  void toTools_WithObjectSchema_KeepsPropertiesRequiredAndExtraKeysWithEagerStreaming() {
    // Arrange
    ToolSpec spec = new ToolSpec("read_file", "Reads a file",
        "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\"}},"
            + "\"required\":[\"path\"],\"additionalProperties\":false}",
        ToolSource.BUILTIN, null);

    // Act
    List<Tool> tools = mapper.toTools(List.of(spec));

    // Assert
    assertThat(tools).hasSize(1);
    Tool tool = tools.getFirst();
    assertThat(tool.name()).isEqualTo("read_file");
    assertThat(tool.description()).contains("Reads a file");
    assertThat(tool.eagerInputStreaming()).contains(true);
    Tool.InputSchema schema = tool.inputSchema();
    assertThat(schema.required()).contains(List.of("path"));
    assertThat(schema.properties().orElseThrow()._additionalProperties())
        .containsEntry("path", JsonValue.from(Map.of("type", "string")));
    assertThat(schema._additionalProperties())
        .containsEntry("additionalProperties", JsonValue.from(false))
        .doesNotContainKeys("type", "properties", "required");
  }

  @Test
  void toInputSchema_WithUnreadableSchema_SendsObjectWithoutProperties() {
    // Arrange
    String schema = "not json";

    // Act
    Tool.InputSchema result = mapper.toInputSchema(schema);

    // Assert
    assertThat(result.properties()).isEmpty();
    assertThat(result.required()).isEmpty();
    assertThat(result._additionalProperties()).isEmpty();
  }
}
