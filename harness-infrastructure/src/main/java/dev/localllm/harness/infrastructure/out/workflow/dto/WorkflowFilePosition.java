package dev.localllm.harness.infrastructure.out.workflow.dto;

/**
 * Place of a node in the editor.
 *
 * @param x distance from the left
 * @param y distance from the top
 */
public record WorkflowFilePosition(double x, double y) {
}
