package dev.localllm.harness.infrastructure.out.tools;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.ToolResult;

import static org.assertj.core.api.Assertions.assertThat;

class EditDiffTest {

  @Test
  void isDiff_WithSuccessfulEditFile_ReturnsTrue() {
    // Arrange
    ToolResult result = new ToolResult("call-1", "edit_file", "Edited a.txt\n@@ -1,1 +1,1 @@",
        false, false, Duration.ZERO);

    // Act
    boolean diff = EditDiff.isDiff(result);

    // Assert
    assertThat(diff).isTrue();
  }

  @Test
  void isDiff_WithFailedEditFile_ReturnsFalse() {
    // Arrange
    ToolResult result = new ToolResult("call-1", "edit_file", "old_string not found",
        true, false, Duration.ZERO);

    // Act
    boolean diff = EditDiff.isDiff(result);

    // Assert
    assertThat(diff).isFalse();
  }

  @Test
  void isDiff_WithOtherTool_ReturnsFalse() {
    // Arrange
    ToolResult result = new ToolResult("call-1", "write_file", "Wrote a.txt",
        false, false, Duration.ZERO);

    // Act
    boolean diff = EditDiff.isDiff(result);

    // Assert
    assertThat(diff).isFalse();
  }
}
