package dev.localllm.harness.adapter.ollama.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Body of {@code POST /api/generate} without a prompt: only changes how long a model stays
 * loaded.
 *
 * @param model model tag
 * @param keepAlive seconds to keep the model loaded; zero unloads it at once
 * @param stream whether the answer is streamed
 */
public record OllamaUnloadRequest(
    String model, @JsonProperty("keep_alive") int keepAlive, boolean stream) {

  /**
   * Request that unloads a model at once.
   *
   * @param model model tag
   */
  public OllamaUnloadRequest(String model) {
    this(model, 0, false);
  }
}
