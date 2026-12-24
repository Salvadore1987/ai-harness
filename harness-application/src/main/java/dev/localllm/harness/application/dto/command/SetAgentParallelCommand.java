package dev.localllm.harness.application.dto.command;

/**
 * Changes how many agents of one turn may work at a time.
 *
 * @param maxParallel the new limit
 */
public record SetAgentParallelCommand(int maxParallel) {
}
