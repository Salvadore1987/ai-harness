package dev.localllm.harness.infrastructure.out.skills;

import java.util.Arrays;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Splits a {@code SKILL.md} into the YAML frontmatter and the instructions. Only {@code name}
 * and {@code description} are read; other fields of the Claude Code format are ignored.
 */
@Component
public class SkillFileParser {

  private static final String DELIMITER = "---";

  private final YAMLMapper yaml = YAMLMapper.builder().build();

  /**
   * Parses the text of a {@code SKILL.md}.
   *
   * @param text content of the file
   * @return name, description and body
   * @throws IllegalArgumentException if there is no frontmatter or it is not a YAML mapping
   */
  public SkillFile parse(String text) {
    String content = text.startsWith("\uFEFF") ? text.substring(1) : text;
    List<String> lines = Arrays.asList(content.split("\\R", -1));
    if (!DELIMITER.equals(lines.getFirst().strip())) {
      throw new IllegalArgumentException("the file must start with a --- frontmatter");
    }
    int end = closingDelimiter(lines);
    JsonNode node = frontmatter(String.join("\n", lines.subList(1, end)));
    String body = String.join("\n", lines.subList(end + 1, lines.size())).strip();
    return new SkillFile(text(node, "name"), text(node, "description"), body);
  }

  private static int closingDelimiter(List<String> lines) {
    for (int i = 1; i < lines.size(); i++) {
      if (DELIMITER.equals(lines.get(i).strip())) {
        return i;
      }
    }
    throw new IllegalArgumentException("the frontmatter is not closed with ---");
  }

  private JsonNode frontmatter(String yamlText) {
    JsonNode node;
    try {
      node = yaml.readTree(yamlText);
    } catch (JacksonException e) {
      throw new IllegalArgumentException(
          "invalid YAML frontmatter: " + e.getOriginalMessage(), e);
    }
    if (node == null || !node.isObject()) {
      throw new IllegalArgumentException("the frontmatter must be a YAML mapping");
    }
    return node;
  }

  private static @Nullable String text(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return value != null && value.isString() ? value.asString().strip() : null;
  }
}
