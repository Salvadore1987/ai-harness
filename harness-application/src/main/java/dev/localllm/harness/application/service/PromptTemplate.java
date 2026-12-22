package dev.localllm.harness.application.service;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Prompt of a workflow node with names in double braces, such as {@code {{plan}}}.
 *
 * @param text the template
 */
public record PromptTemplate(String text) {

  private static final Pattern NAME = Pattern.compile("\\{\\{([^{}]*)}}");

  /**
   * Finds the names the template uses.
   *
   * @return sorted names
   */
  public Set<String> names() {
    Set<String> names = new TreeSet<>();
    NAME.matcher(text).results().forEach(match -> names.add(name(match)));
    return names;
  }

  /**
   * Puts the values in place of the names in one pass: braces inside a value stay as they are.
   *
   * @param values values by name; a name without one becomes empty
   * @return the prompt
   */
  public String render(Map<String, String> values) {
    return NAME.matcher(text).replaceAll(
        match -> Matcher.quoteReplacement(values.getOrDefault(name(match), "")));
  }

  private static String name(MatchResult match) {
    return match.group(1).strip();
  }
}
