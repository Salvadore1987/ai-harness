package dev.localllm.harness.adapter.openai.preset;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;

class OpenAiPresetsTest {

  @Test
  void all_KnownPresets_HaveAddressKeysPageAndTheirDefaultModelInTheModelList() {
    // Arrange
    List<OpenAiPreset> known = OpenAiPresets.all().stream()
        .filter(preset -> !preset.id().equals(OpenAiPresets.CUSTOM))
        .toList();

    // Act & Assert
    assertThat(known).hasSize(8).allSatisfy(preset -> {
      assertThat(preset.preset().kind()).isEqualTo(ProviderKind.OPENAI_COMPATIBLE);
      assertThat(preset.preset().baseUrl()).isNotNull();
      assertThat(preset.preset().baseUrl().getScheme()).isEqualTo("https");
      assertThat(preset.preset().keysPage()).isNotNull();
      assertThat(preset.preset().keyRequired()).isTrue();
      assertThat(preset.preset().models()).extracting(ProviderModel::name)
          .contains(preset.preset().defaultModel());
    });
  }

  @Test
  void all_Ids_AreUniqueAndTheCustomPresetComesLast() {
    // Arrange
    List<String> ids = OpenAiPresets.all().stream().map(OpenAiPreset::id).toList();

    // Act & Assert
    assertThat(ids).doesNotHaveDuplicates().last().isEqualTo(OpenAiPresets.CUSTOM);
  }

  @Test
  void find_ApisThatNeedReasoningBack_AreDeepSeekAndKimi() {
    // Arrange
    List<String> replaying = OpenAiPresets.all().stream()
        .filter(OpenAiPreset::replaysReasoning)
        .map(OpenAiPreset::id)
        .toList();

    // Act & Assert
    assertThat(replaying).containsExactlyInAnyOrder("deepseek", "kimi");
    assertThat(OpenAiPresets.find("mistral")).hasValueSatisfying(
        preset -> assertThat(preset.streamUsage()).isFalse());
    assertThat(OpenAiPresets.find("unknown")).isEmpty();
    assertThat(OpenAiPresets.find(null)).isEmpty();
  }
}
