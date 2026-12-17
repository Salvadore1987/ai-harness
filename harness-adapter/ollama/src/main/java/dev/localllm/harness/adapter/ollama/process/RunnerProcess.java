package dev.localllm.harness.adapter.ollama.process;

/**
 * A process started by Ollama to serve one model.
 *
 * @param pid process identifier
 * @param model value of its {@code --model} argument: a model tag or the path of a weights file
 */
public record RunnerProcess(long pid, String model) {
}
