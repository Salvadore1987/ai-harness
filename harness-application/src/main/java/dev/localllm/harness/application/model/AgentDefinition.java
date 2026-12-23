package dev.localllm.harness.application.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * An agent: a named role with its model, skills and rights.
 *
 * @param name its name, also the name of its file; a draft may have an invalid one
 * @param description when to use the agent, empty if the file has none
 * @param provider provider id, empty if the file has none
 * @param model model of the provider, empty if the file has none
 * @param thinking whether the model thinks before it answers
 * @param skills names of the skills whose text goes into the prompt
 * @param systemPrompt the role: body of the file, unchanged
 * @param permissionMode mode of the agent, {@code null} for the mode of its caller
 * @param memory scope of its own memory, {@code null} if it has none
 * @param extra fields of the file the harness does not apply, in their order; also a
 *     {@code permissionMode} or {@code memory} with a value it does not know
 */
public record AgentDefinition(
    String name,
    String description,
    String provider,
    String model,
    boolean thinking,
    List<String> skills,
    String systemPrompt,
    @Nullable PermissionMode permissionMode,
    @Nullable MemoryScope memory,
    Map<String, @Nullable Object> extra) {

  /**
   * Makes the collections immutable; the extra fields keep their order and empty values.
   */
  public AgentDefinition {
    skills = List.copyOf(skills);
    extra = Collections.unmodifiableMap(new LinkedHashMap<>(extra));
  }
}
