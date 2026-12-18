package dev.localllm.harness.application.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProviderIdTest {

  @Test
  void of_UpperCaseNameOfOlderVersion_ReturnsLowerCaseId() {
    // Act
    ProviderId id = ProviderId.of(" ANTHROPIC ");

    // Assert
    assertThat(id).isEqualTo(ProviderId.ANTHROPIC);
    assertThat(id).hasToString("anthropic");
  }

  @ParameterizedTest
  @ValueSource(strings = {"ollama", "grok-work", "openai2", "a"})
  void new_WithSlug_KeepsValue(String value) {
    // Act
    ProviderId id = new ProviderId(value);

    // Assert
    assertThat(id.value()).isEqualTo(value);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "-grok", "Grok", "grok work", "grok_work",
      "provider-name-longer-than-32-chars"})
  void new_WithInvalidValue_ThrowsIllegalArgument(String value) {
    // Act & Assert
    assertThatThrownBy(() -> new ProviderId(value))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("Invalid provider id");
  }
}
