package dev.localllm.harness.infrastructure.in.cli;

import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.jline.terminal.Attributes;
import org.jline.terminal.Size;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.localllm.harness.infrastructure.TestTerminals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(value = 10, unit = TimeUnit.SECONDS, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class ChoicePromptTest {

  private static final List<String> CHOICES = List.of("Да", "Да, всегда", "Нет");

  private final PipedOutputStream keyboard = new PipedOutputStream();
  private TestTerminals.Captured terminal;

  @BeforeEach
  void setUp() throws IOException {
    terminal = TestTerminals.interactive(new PipedInputStream(keyboard));
    terminal.terminal().setSize(new Size(100, 30));
  }

  @ParameterizedTest
  @CsvSource({
      "'<CR>', 0",
      "'2<CR>', 1",
      "'9<CR>', 0",
      "'<ESC>[B<ESC>[B<CR>', 2",
      "'<ESC>OB<CR>', 1",
      "'<ESC>[A<CR>', 2",
      "'<ESC>[B<ESC>[B<ESC>[B<CR>', 0",
      "'3<ESC>[A<CR>', 1",
      "'2<ESC>[C<ESC>[3~<ESC>[1;5A<ESC>OHx<CR>', 1",
  })
  void choose_Keys_PickTheItem(String keys, int expected) throws IOException {
    // Arrange
    CompletableFuture<OptionalInt> answer = open(CHOICES);

    // Act
    type(keys);

    // Assert
    assertThat(answer).succeedsWithin(Duration.ofSeconds(5)).isEqualTo(OptionalInt.of(expected));
  }

  @Test
  void choose_DigitAlone_DoesNotConfirm() throws IOException {
    // Arrange
    CompletableFuture<OptionalInt> answer = open(CHOICES);

    // Act
    type("2");
    await("› 2  Да, всегда");

    // Assert
    assertThat(answer).isNotDone();
    type("<CR>");
    assertThat(answer).succeedsWithin(Duration.ofSeconds(5));
  }

  @Test
  void choose_Escape_GivesNoItem() throws IOException {
    // Arrange
    CompletableFuture<OptionalInt> answer = open(CHOICES);

    // Act
    type("<ESC>");

    // Assert
    assertThat(answer).succeedsWithin(Duration.ofSeconds(5)).isEqualTo(OptionalInt.empty());
  }

  @Test
  void choose_InputEnds_GivesNoItem() throws IOException {
    // Arrange
    CompletableFuture<OptionalInt> answer = open(CHOICES);

    // Act
    keyboard.close();

    // Assert
    assertThat(answer).succeedsWithin(Duration.ofSeconds(5)).isEqualTo(OptionalInt.empty());
  }

  @Test
  void choose_CtrlC_CancelsAndRestoresTheTerminal() throws IOException {
    // Arrange
    CompletableFuture<OptionalInt> answer = open(CHOICES);

    // Act
    type("\u0003");

    // Assert
    assertThatThrownBy(() -> answer.get(5, TimeUnit.SECONDS))
        .hasCauseInstanceOf(InputCancelledException.class);
    assertThat(terminal.terminal().getAttributes().getLocalFlag(Attributes.LocalFlag.ISIG))
        .isTrue();
  }

  @Test
  void choose_TypedBeforeTheList_IsDropped() throws IOException {
    // Arrange
    type("2<CR>");

    // Act
    CompletableFuture<OptionalInt> answer = open(CHOICES);

    // Assert
    assertThat(answer).isNotDone();
    type("<CR>");
    assertThat(answer).succeedsWithin(Duration.ofSeconds(5)).isEqualTo(OptionalInt.of(0));
  }

  @Test
  void choose_NarrowTerminal_CutsLongItemsAndHidesControlCharacters() throws IOException {
    // Arrange
    terminal.terminal().setSize(new Size(30, 30));

    // Act
    CompletableFuture<OptionalInt> answer = open(List.of("Да", "a\u001b[2K\n" + "b".repeat(80)));
    type("<CR>");

    // Assert
    assertThat(answer).succeedsWithin(Duration.ofSeconds(5));
    assertThat(terminal.plainText()).contains("    2  a�[2K�" + "b".repeat(15) + "…");
  }

  private CompletableFuture<OptionalInt> open(List<String> choices) {
    CompletableFuture<OptionalInt> answer = CompletableFuture.supplyAsync(
        () -> new ChoicePrompt(terminal.terminal(), choices, "отклонить").choose());
    await("↑↓ или 1–" + choices.size());
    return answer;
  }

  private void await(String text) {
    while (!terminal.plainText().contains(text)) {
      Thread.onSpinWait();
    }
  }

  private void type(String keys) throws IOException {
    keyboard.write(keys.replace("<ESC>", "\033").replace("<CR>", "\r")
        .getBytes(StandardCharsets.UTF_8));
    keyboard.flush();
  }
}
