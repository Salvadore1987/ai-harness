package dev.localllm.harness.application.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SecretTest {

  @Test
  void of_PastedWithSpacesAndLineBreak_KeepsTheKeyOnly() {
    // Act
    Secret secret = Secret.of("  sk-test-1234abcd\n");

    // Assert
    assertThat(secret.reveal()).isEqualTo("sk-test-1234abcd");
  }

  @Test
  void toString_Always_HidesEveryCharacter() {
    // Arrange
    Secret secret = Secret.of("sk-test-1234abcd");

    // Act
    String text = secret + " " + String.valueOf(secret);

    // Assert
    assertThat(text).doesNotContain("sk-").doesNotContain("abcd");
  }

  @Test
  void hint_LongKey_ReturnsLastFourCharacters() {
    // Act
    String hint = Secret.of("sk-test-1234abcd").hint();

    // Assert
    assertThat(hint).isEqualTo("abcd");
  }

  @Test
  void hint_ShortKey_ReturnsNothing() {
    // Act
    String hint = Secret.of("abc1234").hint();

    // Assert
    assertThat(hint).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "   ", "sk-test 1234", "sk-\u0007test"})
  void of_BlankOrWithInnerSpaces_Throws(String text) {
    // Act & Assert
    assertThatThrownBy(() -> Secret.of(text))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageNotContaining("sk-");
  }
}
