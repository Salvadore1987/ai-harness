package dev.localllm.harness.application.model;

import java.time.Duration;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ChatCompletionTest {

  @ParameterizedTest
  @CsvSource({
      "COMPLETED, Готово",
      "CANCELLED, Жду",
      "INTERRUPTED, Половина ответа",
      "CANCELLED, ''",
  })
  void storedStatus_HistoryContent_ReturnsTheStatusAndTheAnswerTheUserSaw(TurnStatus status,
      String content) {
    // Arrange
    String stored = new ChatCompletion(content, status, TokenUsage.EMPTY, Duration.ZERO)
        .historyContent();

    // Act
    TurnStatus read = ChatCompletion.storedStatus(stored);
    String answer = ChatCompletion.storedAnswer(stored);

    // Assert
    assertThat(read).isEqualTo(status);
    assertThat(answer).isEqualTo(content);
  }

  @ParameterizedTest
  @CsvSource({
      "[cancelled], CANCELLED",
      "[interrupted], INTERRUPTED",
      "текст [cancelled], COMPLETED",
  })
  void storedStatus_MarkerWithoutLineBreak_IsReadOnlyAsTheWholeText(String stored,
      TurnStatus status) {
    // Act
    TurnStatus read = ChatCompletion.storedStatus(stored);

    // Assert
    assertThat(read).isEqualTo(status);
  }
}
