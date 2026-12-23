package dev.localllm.harness.infrastructure.out.agents;

import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLWriteFeature;

import dev.localllm.harness.application.model.AgentDefinition;
import dev.localllm.harness.infrastructure.out.agents.mapper.AgentFileMapper;

/**
 * Writes an agent file: the known fields, then the extra ones in their order, then the role
 * unchanged. Fields without a value are left out; YAML comments are not kept.
 */
@Component
public class AgentFileWriter {

  // shortcut: a bare U+0085 line break in a field is lost, quote such text if it ever occurs.
  private static final YAMLMapper YAML = YAMLMapper.builder()
      .enable(YAMLWriteFeature.MINIMIZE_QUOTES)
      .enable(YAMLWriteFeature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS)
      .enable(YAMLWriteFeature.LITERAL_BLOCK_STYLE)
      .disable(YAMLWriteFeature.SPLIT_LINES)
      .disable(YAMLWriteFeature.WRITE_DOC_START_MARKER)
      .build();

  private final AgentFileMapper mapper;

  /**
   * Creates the writer.
   *
   * @param mapper converts the values of the fields
   */
  public AgentFileWriter(AgentFileMapper mapper) {
    this.mapper = mapper;
  }

  /**
   * Builds the text of an agent file.
   *
   * @param agent the agent
   * @return content of its file
   */
  public String write(AgentDefinition agent) {
    Map<String, @Nullable Object> fields = new LinkedHashMap<>();
    fields.put("name", agent.name().value());
    putText(fields, "description", agent.description());
    putText(fields, "model", agent.model());
    if (!agent.skills().isEmpty()) {
      fields.put("skills", agent.skills());
    }
    putText(fields, "permissionMode", mapper.fromPermissionMode(agent.permissionMode()));
    putText(fields, "memory", mapper.fromMemoryScope(agent.memory()));
    putText(fields, "provider", agent.provider());
    if (agent.thinking()) {
      fields.put("thinking", true);
    }
    agent.extra().forEach(fields::putIfAbsent);
    return "---\n" + YAML.writeValueAsString(fields) + "---\n" + agent.systemPrompt();
  }

  private static void putText(Map<String, @Nullable Object> fields, String field,
      @Nullable String value) {
    if (value != null && !value.isEmpty()) {
      fields.put(field, value);
    }
  }
}
