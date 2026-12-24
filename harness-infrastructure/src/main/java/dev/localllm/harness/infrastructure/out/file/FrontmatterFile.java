package dev.localllm.harness.infrastructure.out.file;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A markdown file that starts with a YAML frontmatter between two {@code ---} lines.
 *
 * @param yaml text between the {@code ---} lines
 * @param body everything after them, unchanged
 */
public record FrontmatterFile(String yaml, String body) {

  private static final Pattern OPENING = Pattern.compile("\\A\\uFEFF?\\h*---\\h*\\R");
  /** Not indented: an indented {@code ---} is text of a YAML block. */
  private static final Pattern CLOSING = Pattern.compile("(?m)^---\\h*(?:\\R|\\z)");

  /**
   * Splits the text of a file.
   *
   * @param text content of the file
   * @return its two parts, empty if a {@code ---} line is missing
   */
  public static Optional<FrontmatterFile> split(String text) {
    Matcher opening = OPENING.matcher(text);
    Matcher closing = CLOSING.matcher(text);
    if (!opening.find() || !closing.find(opening.end())) {
      return Optional.empty();
    }
    return Optional.of(new FrontmatterFile(
        text.substring(opening.end(), closing.start()), text.substring(closing.end())));
  }
}
