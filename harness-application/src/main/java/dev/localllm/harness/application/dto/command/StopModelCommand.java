package dev.localllm.harness.application.dto.command;

/**
 * Unloads a model from memory.
 *
 * @param target name of the loaded model, the {@code :latest} tag may be omitted, or the
 *     identifier of the process serving it
 */
public record StopModelCommand(String target) {
}
