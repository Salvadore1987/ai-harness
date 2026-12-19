package dev.localllm.harness.infrastructure.in.cli;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.in.cli.handlers.InputErrorHandler;

class TerminalConsolePromptTest {

  @Test
  void interactive_RealTerminalOrPipe_TellsWhetherSomeoneCanAnswer() {
    // Arrange
    TerminalConsolePrompt terminal =
        new TerminalConsolePrompt(TestTerminals.interactive().terminal());
    TerminalConsolePrompt pipe = new TerminalConsolePrompt(TestTerminals.dumb().terminal());

    // Act & Assert
    assertThat(terminal.interactive()).isTrue();
    assertThat(pipe.interactive()).isFalse();
  }

  @Test
  void ask_WhenInputEnds_AnswersEmpty() {
    // Arrange
    TerminalConsolePrompt prompt =
        new TerminalConsolePrompt(TestTerminals.interactive().terminal());

    // Act
    String answer = prompt.ask("Модель: ");
    String secret = prompt.askSecret("Ключ: ");

    // Assert
    assertThat(answer).isEmpty();
    assertThat(secret).isEmpty();
  }

  @Test
  void describe_CancelledInput_SaysNothingChanged() {
    // Arrange
    InputErrorHandler handler = new InputErrorHandler();
    InputCancelledException error = new InputCancelledException();

    // Act & Assert
    assertThat(handler.supports(error)).isTrue();
    assertThat(handler.describe(error)).isEqualTo("Ввод прерван, ничего не изменено");
  }
}
