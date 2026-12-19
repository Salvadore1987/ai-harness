package dev.localllm.harness.adapter.openai.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.openai.models.chat.completions.ChatCompletionAssistantMessageParam;
import com.openai.models.completions.CompletionUsage;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;

class OpenAiNativeHintsTest {

  @Test
  void registerHints_SdkModels_AreReflectiveWithTheirConstructorsAndMethods() {
    // Arrange
    RuntimeHints hints = new RuntimeHints();

    // Act
    new OpenAiConfig.OpenAiNativeHints().registerHints(hints, getClass().getClassLoader());

    // Assert
    assertThat(RuntimeHintsPredicates.reflection()
        .onType(CompletionUsage.PromptTokensDetails.class)
        .withMemberCategory(MemberCategory.INVOKE_DECLARED_CONSTRUCTORS)).accepts(hints);
    assertThat(RuntimeHintsPredicates.reflection()
        .onType(ChatCompletionAssistantMessageParam.Content.Serializer.class)
        .withMemberCategory(MemberCategory.INVOKE_DECLARED_CONSTRUCTORS)).accepts(hints);
    assertThat(RuntimeHintsPredicates.reflection().onType(OpenAiProperties.class))
        .accepts(hints);
  }

  @Test
  void modelClasses_ClassPath_ListsOnlyTheModelsTheAdapterUses() {
    // Act
    List<String> names =
        OpenAiConfig.OpenAiNativeHints.modelClasses(getClass().getClassLoader());

    // Assert
    assertThat(names)
        .contains("com.openai.core.JsonField", "com.openai.models.completions.CompletionUsage")
        .noneMatch(name -> name.startsWith("com.openai.models.beta."))
        .noneMatch(name -> name.startsWith("com.openai.models.realtime."))
        .hasSizeLessThan(2_000);
  }
}
