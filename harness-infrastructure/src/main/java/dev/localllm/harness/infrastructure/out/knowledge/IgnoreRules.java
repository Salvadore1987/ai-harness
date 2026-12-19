package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * The {@code .gitignore} and {@code .harnessignore} rules of one directory.
 *
 * <p>Supported: comments, {@code !} negation, a trailing {@code /} for directories only, a
 * leading or inner {@code /} anchoring the pattern to the directory, {@code *}, {@code ?},
 * {@code [...]} and {@code **}. The last matching rule wins, as in Git.
 */
final class IgnoreRules {

  /** Names of the ignore files, read in this order. */
  static final List<String> FILES = List.of(".gitignore", ".harnessignore");

  private final List<Rule> rules;

  private IgnoreRules(List<Rule> rules) {
    this.rules = rules;
  }

  /**
   * Reads the ignore files of a directory.
   *
   * @param directory the directory
   * @return its rules; none when it has no ignore files
   */
  static IgnoreRules read(Path directory) {
    List<Rule> rules = new ArrayList<>();
    for (String name : FILES) {
      Path file = directory.resolve(name);
      if (!Files.isRegularFile(file)) {
        continue;
      }
      try {
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
          Rule rule = parse(line);
          if (rule != null) {
            rules.add(rule);
          }
        }
      } catch (IOException e) {
        throw new UncheckedIOException("Cannot read " + file, e);
      }
    }
    return new IgnoreRules(rules);
  }

  /**
   * Tells whether there are no rules.
   *
   * @return {@code true} without rules
   */
  boolean isEmpty() {
    return rules.isEmpty();
  }

  /**
   * Matches a path against the rules.
   *
   * @param relative path relative to the directory of the rules
   * @param directory whether the path is a directory
   * @return {@code TRUE} if ignored, {@code FALSE} if a negation re-includes it, {@code null}
   *     if no rule matches
   */
  @Nullable Boolean match(Path relative, boolean directory) {
    Boolean result = null;
    Path name = relative.getFileName();
    for (Rule rule : rules) {
      if (rule.directoryOnly() && !directory) {
        continue;
      }
      Path target = rule.anchored() ? relative : name;
      if (target != null && rule.matcher().matches(target)) {
        result = !rule.negated();
      }
    }
    return result;
  }

  static @Nullable Rule parse(String line) {
    String pattern = line.stripTrailing();
    if (pattern.isEmpty() || pattern.startsWith("#")) {
      return null;
    }
    boolean negated = pattern.startsWith("!");
    if (negated) {
      pattern = pattern.substring(1);
    }
    if (pattern.startsWith("\\")) {
      pattern = pattern.substring(1);
    }
    boolean directoryOnly = pattern.endsWith("/");
    while (pattern.endsWith("/")) {
      pattern = pattern.substring(0, pattern.length() - 1);
    }
    if (pattern.startsWith("**/")) {
      pattern = pattern.substring(3);
    }
    boolean anchored = pattern.contains("/");
    if (pattern.startsWith("/")) {
      pattern = pattern.substring(1);
    }
    if (pattern.isEmpty()) {
      return null;
    }
    String glob = pattern.replace("{", "\\{").replace("}", "\\}");
    PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + glob);
    return new Rule(matcher, negated, directoryOnly, anchored);
  }

  record Rule(PathMatcher matcher, boolean negated, boolean directoryOnly, boolean anchored) {
  }
}
