package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code model.running}.
 *
 * @param models loaded models; empty for providers that run models remotely
 */
public record RunningModelListResult(List<RunningModelDto> models) {
}
