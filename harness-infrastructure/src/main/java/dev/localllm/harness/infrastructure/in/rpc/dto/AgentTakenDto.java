package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * An agent that already has the name of the imported one.
 *
 * @param scope {@code global} or {@code project}
 * @param revision revision to replace it with
 */
public record AgentTakenDto(
    String scope,
    String revision) {
}
