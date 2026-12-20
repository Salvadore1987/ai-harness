package dev.localllm.harness.application.model;

import java.util.Arrays;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

/**
 * One entry of the permission settings: a tool name such as {@code http_fetch}, or
 * {@code run_command(pattern)} where {@code *} stands for any text.
 *
 * @param tool tool the rule is about
 * @param commandPattern pattern of the whole command; {@code null} for any call of the tool
 */
public record PermissionRule(String tool, @Nullable String commandPattern) {

  /** Tool whose rules may have a pattern. */
  public static final String COMMAND_TOOL = "run_command";

  private static final String PATTERN_START = COMMAND_TOOL + "(";

  /**
   * Reads an entry of the settings.
   *
   * @param text entry text
   * @return the rule
   * @throws IllegalArgumentException if the entry is neither a tool name nor a command pattern
   */
  public static PermissionRule parse(String text) {
    String entry = text.strip();
    if (entry.startsWith(PATTERN_START) && entry.endsWith(")")) {
      String pattern = entry.substring(PATTERN_START.length(), entry.length() - 1).strip();
      if (!pattern.isEmpty()) {
        return new PermissionRule(COMMAND_TOOL, pattern);
      }
    } else if (!entry.isEmpty() && entry.chars().noneMatch(
        c -> c == '(' || c == ')' || c == '*' || Character.isWhitespace(c))) {
      return new PermissionRule(entry, null);
    }
    throw new IllegalArgumentException("Invalid permission rule: " + text);
  }

  /**
   * Tells whether the rule covers a call completely.
   *
   * @param toolName called tool
   * @param command the command of {@value #COMMAND_TOOL}; {@code null} for other tools
   * @return {@code true} if the tool and the whole command match
   */
  public boolean covers(String toolName, @Nullable String command) {
    if (!tool.equals(toolName)) {
      return false;
    }
    if (commandPattern == null) {
      return true;
    }
    return command != null
        && Pattern.compile(glob(commandPattern), Pattern.DOTALL).matcher(command.strip()).matches();
  }

  /**
   * Tells whether the rule matches a command that starts at any word of a text, so that
   * {@code xargs rm -rf} and {@code /bin/rm -rf} match a rule for {@code rm}.
   *
   * @param text part of a command line
   * @return {@code true} if a command of the rule is found
   */
  boolean occursIn(String text) {
    // File names ignore the case on macOS, so RM runs rm.
    return tool.equals(COMMAND_TOOL) && (commandPattern == null
        || Pattern.compile("(?:^|[\\s/])" + glob(commandPattern) + "\\z",
            Pattern.DOTALL | Pattern.CASE_INSENSITIVE).matcher(text).find());
  }

  private static String glob(String pattern) {
    return Arrays.stream(pattern.split("\\*", -1))
        .map(Pattern::quote)
        .collect(Collectors.joining(".*"));
  }

  /**
   * The entry as it is written in the settings.
   *
   * @return text that {@link #parse} reads back
   */
  @Override
  public String toString() {
    return commandPattern == null ? tool : tool + "(" + commandPattern + ")";
  }
}
