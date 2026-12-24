package dev.localllm.harness.application.model;

import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * What a workflow node or an agent works with. A node without an agent has no role, name,
 * permission mode and memory.
 *
 * @param provider provider id
 * @param model model of the provider
 * @param thinking whether the model thinks before it answers
 * @param tools names of the only tools it gets, {@code null} for all of them
 * @param skills names of the skills whose text goes into the prompt
 * @param role the role that goes into the prompt, {@code null} without an agent
 * @param agent name of the agent, {@code null} without one
 * @param permissionMode mode the agent asks for, {@code null} for the mode of its caller
 * @param memory scope of the memory of the agent, {@code null} if it has none
 */
public record AgentProfile(
    String provider,
    String model,
    boolean thinking,
    @Nullable List<String> tools,
    List<String> skills,
    @Nullable String role,
    @Nullable AgentName agent,
    @Nullable PermissionMode permissionMode,
    @Nullable MemoryScope memory) {

  /**
   * Makes the lists immutable.
   */
  public AgentProfile {
    tools = tools == null ? null : List.copyOf(tools);
    skills = List.copyOf(skills);
  }

  /**
   * The own memory of the agent.
   *
   * @return the memory; {@code null} without an agent or if its file sets none
   */
  public @Nullable AgentMemory ownMemory() {
    return agent == null || memory == null ? null : new AgentMemory(agent.value(), memory);
  }
}
