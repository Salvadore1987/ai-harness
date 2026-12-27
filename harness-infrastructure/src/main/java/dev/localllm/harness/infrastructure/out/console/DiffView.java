package dev.localllm.harness.infrastructure.out.console;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jline.utils.AttributedStyle;

/**
 * A unified diff of one hunk for the terminal: every line has its number in the file instead of
 * the {@code @@} header.
 *
 * @param lines the lines of the hunk
 * @param added how many lines are added
 * @param removed how many lines are removed
 */
public record DiffView(List<Line> lines, int added, int removed) {

  /** Style of added lines. */
  public static final AttributedStyle ADDED_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.GREEN);
  /** Style of removed lines. */
  public static final AttributedStyle REMOVED_STYLE =
      AttributedStyle.DEFAULT.foreground(AttributedStyle.RED);
  private static final Pattern HUNK = Pattern.compile("@@ -(\\d+),\\d+ \\+(\\d+),\\d+ @@");

  /**
   * A line of the diff.
   *
   * @param text number, marker and text
   * @param style style of the whole line
   */
  public record Line(String text, AttributedStyle style) {
  }

  /**
   * Reads a diff.
   *
   * @param unified unified diff of one hunk; what stands before the hunk is left out
   * @return the lines with their numbers: the old one for removed lines, the new one for others
   */
  public static DiffView of(String unified) {
    List<Line> lines = new ArrayList<>();
    int oldNumber = 0;
    int newNumber = 0;
    int added = 0;
    int removed = 0;
    boolean inHunk = false;
    for (String text : unified.lines().toList()) {
      // A lone carriage return or a cut output leaves a line without its marker.
      String line = text.isEmpty() ? " " : text;
      if (!inHunk) {
        Matcher hunk = HUNK.matcher(line);
        if (hunk.matches()) {
          inHunk = true;
          oldNumber = Integer.parseInt(hunk.group(1));
          newNumber = Integer.parseInt(hunk.group(2));
        }
      } else if (line.startsWith("+")) {
        lines.add(numbered(newNumber++, line, ADDED_STYLE));
        added++;
      } else if (line.startsWith("-")) {
        lines.add(numbered(oldNumber++, line, REMOVED_STYLE));
        removed++;
      } else {
        lines.add(numbered(newNumber++, line, AttributedStyle.DEFAULT));
        oldNumber++;
      }
    }
    return new DiffView(lines, added, removed);
  }

  private static Line numbered(int number, String line, AttributedStyle style) {
    return new Line(
        String.format(Locale.ROOT, "%4d %s %s", number, line.charAt(0), line.substring(1)), style);
  }
}
