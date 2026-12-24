package dev.localllm.harness.application.service;

import java.util.LinkedHashMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.model.AgentDefinition;

/**
 * The field {@code harness-model: <provider>/<model>}, which keeps the model of an agent in a file
 * exported with {@code model: inherit}.
 */
final class HarnessModel {

  /** Value with which a subagent of Claude Code takes the model of its conversation. */
  static final String INHERIT = "inherit";

  private static final String FIELD = "harness-model";

  private HarnessModel() {
  }

  /**
   * Moves the provider and the model into the field.
   *
   * @param agent the agent
   * @param mapper builds the changed agent
   * @return agent with {@code model: inherit}; the same one if it names no provider, since its
   *     model is already one for Claude Code
   */
  static AgentDefinition hide(AgentDefinition agent, AgentApplicationMapper mapper) {
    if (agent.provider().isBlank()) {
      return agent;
    }
    Map<String, @Nullable Object> extra = new LinkedHashMap<>(agent.extra());
    extra.put(FIELD, agent.provider() + "/" + agent.model());
    return mapper.withModel(agent, "", INHERIT, extra);
  }

  /**
   * Takes the provider and the model back out of the field.
   *
   * @param agent the agent
   * @param mapper builds the changed agent
   * @return agent without the field; the same one if the field is absent or cannot be read
   */
  static AgentDefinition restore(AgentDefinition agent, AgentApplicationMapper mapper) {
    // A name of a model may have slashes, an id of a provider may not.
    int slash = agent.extra().get(FIELD) instanceof String text ? text.indexOf('/') : -1;
    if (slash < 1) {
      return agent;
    }
    Map<String, @Nullable Object> extra = new LinkedHashMap<>(agent.extra());
    String value = String.valueOf(extra.remove(FIELD));
    return mapper.withModel(agent, value.substring(0, slash), value.substring(slash + 1), extra);
  }
}
