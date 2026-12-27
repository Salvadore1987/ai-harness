package dev.localllm.harness.infrastructure.out.console;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StatusLineTest {

  @Test
  void render_WideWindow_PutsTheModelAndTheShareToTheRight() {
    // Act
    String line = new StatusLine("manual", "qwen3.5:27b", 0).render(70).toString();

    // Assert
    assertThat(line).hasSize(70).startsWith("● manual спрашивает перед изменениями  ")
        .endsWith("  qwen3.5:27b · контекст <1 %");
  }

  @Test
  void render_NarrowWindow_DropsTheMeaningAndThenCutsTheModel() {
    // Arrange
    StatusLine line = new StatusLine("accept-edits", "qwen3.5:27b", 12);

    // Act & Assert
    assertThat(line.render(50).toString()).hasSize(50).startsWith("● accept-edits   ")
        .endsWith("контекст 12 %");
    assertThat(line.render(20).toString()).isEqualTo("● accept-edits  qwe…");
  }

  @Test
  void render_ContextNotMeasured_ShowsOnlyTheModel() {
    // Act & Assert
    assertThat(new StatusLine("plan", "qwen", null).render(60).toString())
        .doesNotContain("контекст").endsWith(" qwen");
  }
}
