package dev.localllm.harness.infrastructure.out.agents;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLParser;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;
import dev.localllm.harness.infrastructure.out.file.FrontmatterFile;

/**
 * Reads an agent file: fields of the Claude Code subagents and of the harness in the
 * frontmatter, the role in the body.
 *
 * <p>A missing field does not make the file unreadable. Fields the harness does not apply, and a
 * {@code permissionMode} or {@code memory} it does not know, go to the extra ones. What saving
 * would lose without a word, such as a repeated field or an alias, makes the file unreadable.
 */
@Component
public class AgentFileParser {

  private static final TypeReference<LinkedHashMap<String, @Nullable Object>> FIELDS =
      new TypeReference<>() { };
  private static final YAMLMapper YAML = YAMLMapper.builder()
      .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .build();

  private final AgentFileMapper mapper;

  /**
   * Creates the parser.
   *
   * @param mapper converts the values of the fields
   */
  public AgentFileParser(AgentFileMapper mapper) {
    this.mapper = mapper;
  }

  /**
   * Parses the text of an agent file.
   *
   * @param text content of the file
   * @return the agent
   * @throws IllegalArgumentException if the file cannot be read; the message is for the user
   */
  public AgentDefinition parse(String text) {
    FrontmatterFile file = FrontmatterFile.split(text).orElseThrow(() ->
        new IllegalArgumentException("файл должен начинаться с полей между строками ---"));
    Map<String, @Nullable Object> fields = fields(file.yaml());
    String name = text(fields, "name");
    if (!AgentName.isValid(name)) {
      throw new IllegalArgumentException(
          "name — до 64 символов: строчные латинские буквы, цифры и дефис");
    }
    String description = text(fields, "description");
    String provider = text(fields, "provider");
    String model = text(fields, "model");
    boolean thinking = thinking(fields.remove("thinking"));
    List<String> skills = skills(fields.remove("skills"));
    PermissionMode permissionMode = known(fields, "permissionMode", mapper::toPermissionMode);
    MemoryScope memory = known(fields, "memory", mapper::toMemoryScope);
    return new AgentDefinition(new AgentName(name), description, provider, model, thinking,
        skills, file.body(), permissionMode, memory, fields);
  }

  private static Map<String, @Nullable Object> fields(String yaml) {
    try {
      checkTokens(yaml);
      return YAML.readValue(yaml, FIELDS);
    } catch (JacksonException e) {
      // The frontmatter starts on the second line of the file.
      String line = e.getLocation() == null || e.getLocation().getLineNr() < 1
          ? "" : "строка " + (e.getLocation().getLineNr() + 1) + ": ";
      throw new IllegalArgumentException(line + e.getOriginalMessage(), e);
    }
  }

  /** Rejects aliases: Jackson reads {@code *name} as the text {@code name}. */
  private static void checkTokens(String yaml) {
    try (JsonParser parser = YAML.createParser(yaml)) {
      if (parser.nextToken() != JsonToken.START_OBJECT) {
        throw new IllegalArgumentException(
            "между строками --- должны быть поля вида имя: значение");
      }
      while (parser.nextToken() != null) {
        if (parser instanceof YAMLParser current && current.isCurrentAlias()) {
          throw new IllegalArgumentException("ссылки YAML (*имя) не поддерживаются");
        }
      }
    }
  }

  private static String text(Map<String, @Nullable Object> fields, String field) {
    Object value = fields.remove(field);
    if (value == null) {
      return "";
    }
    if (value instanceof String text) {
      return text;
    }
    throw new IllegalArgumentException(field + " должно быть строкой");
  }

  private static boolean thinking(@Nullable Object value) {
    if (value == null) {
      return false;
    }
    if (value instanceof Boolean flag) {
      return flag;
    }
    throw new IllegalArgumentException("thinking должно быть true или false");
  }

  /** A list or, as Claude Code also allows, names separated by commas. */
  private static List<String> skills(@Nullable Object value) {
    if (value == null) {
      return List.of();
    }
    if (value instanceof String names) {
      return Arrays.stream(names.split(",")).map(String::strip)
          .filter(name -> !name.isEmpty()).toList();
    }
    if (value instanceof List<?> names && names.stream().allMatch(String.class::isInstance)) {
      return names.stream().map(String.class::cast).toList();
    }
    throw new IllegalArgumentException("skills должно быть списком имён");
  }

  /** Takes a field out of the map only if its value is known. */
  private static <T> @Nullable T known(Map<String, @Nullable Object> fields, String field,
      Function<String, @Nullable T> converter) {
    T value = fields.get(field) instanceof String text ? converter.apply(text) : null;
    if (value != null) {
      fields.remove(field);
    }
    return value;
  }
}
