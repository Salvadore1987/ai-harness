package dev.localllm.harness.infrastructure.out.skills;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

import dev.localllm.harness.infrastructure.out.file.FrontmatterFile;

/**
 * Reads the frontmatter and the instructions of a {@code SKILL.md}. Only {@code name}
 * and {@code description} are read; other fields of the Claude Code format are ignored.
 */
@Component
public class SkillFileParser {

  private final YAMLMapper yaml = YAMLMapper.builder().build();

  /**
   * Parses the text of a {@code SKILL.md}.
   *
   * @param text content of the file
   * @return name, description and body
   * @throws IllegalArgumentException if there is no frontmatter or it is not a YAML mapping
   */
  public SkillFile parse(String text) {
    FrontmatterFile file = FrontmatterFile.split(text).orElseThrow(() ->
        new IllegalArgumentException("the file must start with a frontmatter between --- lines"));
    JsonNode node = frontmatter(file.yaml());
    String body = file.body().replaceAll("\\R", "\n").strip();
    return new SkillFile(text(node, "name"), text(node, "description"), body);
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
