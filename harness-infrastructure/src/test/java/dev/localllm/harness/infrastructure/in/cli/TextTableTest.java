package dev.localllm.harness.infrastructure.in.cli;

import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TextTableTest {

  @Test
  void lines_WithCellsLongerThanHeaders_WidensColumnsToTheLongestCell() {
    // Arrange
    TextTable table = new TextTable(List.of(
        TextTable.Column.left("МОДЕЛЬ"),
        TextTable.Column.right("ПАРАМ."),
        TextTable.Column.left("ВОЗМОЖНОСТИ")))
        .addRow("hf.co/author/model-GGUF:IQ2_M", "1.86B", "thinking tools")
        .addRow("bge-m3:latest", "566.70M", "");

    // Act
    List<String> lines = table.lines();

    // Assert
    assertThat(lines).containsExactly(
        "МОДЕЛЬ                          ПАРАМ.  ВОЗМОЖНОСТИ",
        "hf.co/author/model-GGUF:IQ2_M    1.86B  thinking tools",
        "bge-m3:latest                  566.70M");
  }

  @Test
  void lines_WithoutRows_PrintsTheHeaderOnly() {
    // Arrange
    TextTable table = new TextTable(List.of(
        TextTable.Column.left("A"), TextTable.Column.right("BB")));

    // Act
    List<String> lines = table.lines();

    // Assert
    assertThat(lines).containsExactly("A  BB");
  }

  @Test
  void addRow_WithWrongNumberOfCells_Throws() {
    // Arrange
    TextTable table = new TextTable(List.of(TextTable.Column.left("A")));

    // Act & Assert
    assertThatThrownBy(() -> table.addRow("x", "y"))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessage("Expected 1 cells, got 2");
  }
}
