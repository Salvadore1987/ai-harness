package dev.localllm.harness.infrastructure.in.rpc.dto;

import java.util.List;

/**
 * Result of {@code model.list}.
 *
 * @param models models of the current provider
 */
public record ModelListResult(List<ModelSummaryDto> models) {
}
