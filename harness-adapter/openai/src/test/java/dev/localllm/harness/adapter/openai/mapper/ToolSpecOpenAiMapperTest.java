package dev.localllm.harness.adapter.openai.mapper;

import java.util.List;

import com.openai.core.JsonValue;
import com.openai.models.FunctionDefinition;
import com.openai.models.FunctionParameters;
import com.openai.models.chat.completions.ChatCompletionTool;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;

import static org.assertj.core.api.Assertions.assertThat;

class ToolSpecOpenAiMapperTest {

  private final ToolSpecOpenAiMapper mapper = Mappers.getMapper(ToolSpecOpenAiMapper.class);

  @Test
  void toTools_WithSchema_SendsItAsTheFunctionParameters() {
    // Arrange
    ToolSpec tool = new ToolSpec("read_file", "Reads a file",
        "{\"type\":\"object\",\"properties\":{\"path\":{\"type\":\"string\"}},"
            + "\"required\":[\"path\"]}", ToolSource.BUILTIN, null);

    // Act
    List<ChatCompletionTool> tools = mapper.toTools(List.of(tool));

    // Assert
    FunctionDefinition function = tools.get(0).function().orElseThrow().functionOrThrow();
    assertThat(function.name()).contains("read_file");
    assertThat(function.description()).contains("Reads a file");
    FunctionParameters parameters = function.parameters().orElseThrow();
    assertThat(parameters._allProperties())
        .containsEntry("type", JsonValue.from("object"))
        .containsEntry("required", JsonValue.from(List.of("path")))
        .containsKey("properties");
  }

  @Test
  void toParameters_WithUnreadableSchema_SendsAnObjectWithoutProperties() {
    // Act
    FunctionParameters parameters = mapper.toParameters("not json");

    // Assert
    assertThat(parameters._allProperties())
        .containsEntry("type", JsonValue.from("object"))
        .containsKey("properties");
  }
}
