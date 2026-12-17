package dev.localllm.harness.infrastructure.in.cli;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Plain-text table for the terminal: each column is as wide as its longest cell, text is
 * aligned left and numbers right, columns are separated by two spaces. Trailing spaces are
 * dropped, so an empty last cell leaves no padding behind.
 */
final class TextTable {

  /** How a column aligns its cells. */
  enum Align { LEFT, RIGHT }

  /**
   * A column of the table.
   *
   * @param header title shown in the first line
   * @param align alignment of the header and the cells
   */
  record Column(String header, Align align) {

    static Column left(String header) {
      return new Column(header, Align.LEFT);
    }

    static Column right(String header) {
      return new Column(header, Align.RIGHT);
    }
  }

  private static final String GAP = "  ";

  private final List<Column> columns;
  private final List<List<String>> rows = new ArrayList<>();

  TextTable(List<Column> columns) {
    this.columns = List.copyOf(columns);
  }

  /**
   * Adds a row; it must have one cell per column.
   *
   * @param cells cell texts in column order
   * @return this table
   */
  TextTable addRow(String... cells) {
    if (cells.length != columns.size()) {
      throw new IllegalArgumentException(
          "Expected " + columns.size() + " cells, got " + cells.length);
    }
    rows.add(List.of(cells));
    return this;
  }

  /**
   * Renders the header and the rows.
   *
   * @return one line per row, the header first
   */
  List<String> lines() {
    List<String> headers = columns.stream().map(Column::header).toList();
    int[] widths = new int[columns.size()];
    for (List<String> row : allRows(headers)) {
      for (int i = 0; i < row.size(); i++) {
        widths[i] = Math.max(widths[i], row.get(i).length());
      }
    }
    List<String> lines = new ArrayList<>();
    for (List<String> row : allRows(headers)) {
      lines.add(render(row, widths));
    }
    return lines;
  }

  private List<List<String>> allRows(List<String> headers) {
    List<List<String>> all = new ArrayList<>(Collections.singletonList(headers));
    all.addAll(rows);
    return all;
  }

  private String render(List<String> row, int[] widths) {
    StringBuilder line = new StringBuilder();
    for (int i = 0; i < row.size(); i++) {
      if (i > 0) {
        line.append(GAP);
      }
      String cell = row.get(i);
      String padding = " ".repeat(widths[i] - cell.length());
      if (columns.get(i).align() == Align.RIGHT) {
        line.append(padding).append(cell);
      } else {
        line.append(cell).append(padding);
      }
    }
    return line.toString().stripTrailing();
  }
}
