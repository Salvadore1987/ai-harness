package dev.localllm.harness.adapter.openai.mapper;

import com.openai.core.JsonValue;
import com.openai.models.models.Model;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.model.ModelCapability;
import dev.localllm.harness.application.model.ModelInfo;

import static org.assertj.core.api.Assertions.assertThat;

class ModelInfoOpenAiMapperTest {

  private final ModelInfoOpenAiMapper mapper = Mappers.getMapper(ModelInfoOpenAiMapper.class);

  @Test
  void toModelInfo_ForReasoningModel_OffersToolsAndThinking() {
    // Act
    ModelInfo model = mapper.toModelInfo("deepseek-reasoner", true);

    // Assert
    assertThat(model.name()).isEqualTo("deepseek-reasoner");
    assertThat(model.parameterSize()).isEqualTo(ModelInfoOpenAiMapper.NOT_APPLICABLE);
    assertThat(model.quantization()).isEqualTo(ModelInfoOpenAiMapper.NOT_APPLICABLE);
    assertThat(model.capabilities())
        .containsExactlyInAnyOrder(ModelCapability.TOOLS, ModelCapability.THINKING);
  }

  @Test
  void toContextLength_WithSeveralFields_TakesTheFirstPositiveOneInOrder() {
    // Arrange
    Model model = Model.builder().id("m").created(1).ownedBy("x")
        .putAdditionalProperty("context_length", JsonValue.from(0))
        .putAdditionalProperty("max_input_tokens", JsonValue.from(128_000))
        .putAdditionalProperty("context_window", JsonValue.from(200_000))
        .build();

    // Act & Assert
    assertThat(mapper.toContextLength(model)).contains(200_000);
  }

  @Test
  void toContextLength_WithoutWindowFields_IsEmpty() {
    // Arrange
    Model model = Model.builder().id("m").created(1).ownedBy("x")
        .putAdditionalProperty("context_length", JsonValue.from("big"))
        .build();

    // Act & Assert
    assertThat(mapper.toContextLength(model)).isEmpty();
  }
}
