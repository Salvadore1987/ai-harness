package dev.localllm.harness.infrastructure.in.cli;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import org.jline.terminal.Size;
import org.junit.jupiter.api.Test;

import dev.localllm.harness.infrastructure.TestTerminals;
import dev.localllm.harness.infrastructure.out.console.StatusLine;

import static org.assertj.core.api.Assertions.assertThat;

class StatusLineReaderTest {

  @Test
  void readLine_ShowsTheStatusUnderTheInputAndErasesItAtTheEnd() {
    // Arrange
    TestTerminals.Captured terminal = TestTerminals.interactive(
        new ByteArrayInputStream("hi\r".getBytes(StandardCharsets.UTF_8)));
    terminal.terminal().setSize(new Size(60, 20));
    StatusLineReader reader = new StatusLineReader(terminal.terminal(), "test",
        () -> new StatusLine("manual", "qwen", 3));

    // Act
    String line = reader.readLine("› ");
    reader.refresh();

    // Assert
    assertThat(line).isEqualTo("hi");
    assertThat(terminal.plainText()).containsOnlyOnce("● manual");
    assertThat(terminal.rawText().substring(terminal.rawText().lastIndexOf("контекст")))
        .contains("\u001b[K");
  }
}
