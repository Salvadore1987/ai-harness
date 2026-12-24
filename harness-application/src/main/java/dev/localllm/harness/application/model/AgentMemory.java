package dev.localllm.harness.application.model;

/**
 * The own long-term memory of an agent.
 *
 * @param agent name of the agent; agents of one name share the memory
 * @param scope where its entries belong, set by the file of the agent
 */
public record AgentMemory(String agent, MemoryScope scope) {
}
