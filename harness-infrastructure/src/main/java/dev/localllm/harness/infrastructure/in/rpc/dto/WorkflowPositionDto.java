package dev.localllm.harness.infrastructure.in.rpc.dto;

/**
 * Place of a node on the canvas.
 *
 * @param x horizontal
 * @param y vertical
 */
public record WorkflowPositionDto(
    double x, double y) {
}
