package dev.localllm.harness.adapter.openai.preset;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderPreset;

class OpenAiPresetTest {

  @ParameterizedTest
  @CsvSource({
      "'', MEDIUM, medium",
      "'low,medium,high', HIGH, high",
      "'low,high,max', MEDIUM, high",
      "'none,low,high,max', LOW, low",
      "'low,medium', XHIGH, medium"})
  void effortFor_ConfiguredEffort_GivesTheNearestTheApiAccepts(
      String accepted, String configured, String expected) {
    // Arrange
    List<String> efforts = accepted.isEmpty() ? List.of() : List.of(accepted.split(","));
    OpenAiPreset preset = new OpenAiPreset(new ProviderPreset("test", "Test",
        ProviderKind.OPENAI_COMPATIBLE, null, null, false, null, false, List.of(), List.of()),
        false, true, efforts);

    // Act
    String effort = preset.effortFor(configured);

    // Assert
    assertThat(effort).isEqualTo(expected);
  }
}
