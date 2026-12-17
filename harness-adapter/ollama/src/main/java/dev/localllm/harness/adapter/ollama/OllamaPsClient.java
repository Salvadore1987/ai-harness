package dev.localllm.harness.adapter.ollama;

import java.util.List;
import java.util.Objects;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import dev.localllm.harness.adapter.ollama.config.OllamaProperties;
import dev.localllm.harness.adapter.ollama.dto.OllamaRunningModels;
import dev.localllm.harness.adapter.ollama.dto.OllamaUnloadRequest;

/**
 * Reads and unloads the loaded models: calls that Spring AI's {@code OllamaApi} does not cover.
 */
@Component
public class OllamaPsClient {

  private final RestClient restClient;

  /**
   * Creates the client.
   *
   * @param restClientBuilder auto-configured HTTP client builder
   * @param properties Ollama settings with the server address
   */
  public OllamaPsClient(RestClient.Builder restClientBuilder, OllamaProperties properties) {
    this.restClient = restClientBuilder.clone().baseUrl(properties.ollamaBaseUrl()).build();
  }

  /**
   * Returns the models Ollama currently holds in memory.
   *
   * @return loaded models, empty if none is loaded
   * @throws RestClientException if the server cannot be reached or answers with an error
   */
  public List<OllamaRunningModels.RunningModel> runningModels() {
    OllamaRunningModels running = restClient.get()
        .uri("/api/ps")
        .retrieve()
        .body(OllamaRunningModels.class);
    return running == null ? List.of() : Objects.requireNonNullElse(running.models(), List.of());
  }

  /**
   * Unloads a model the way {@code ollama stop} does: an empty request with a zero keep-alive.
   *
   * @param model model tag
   * @throws RestClientException if the server cannot be reached or answers with an error
   */
  public void unload(String model) {
    restClient.post()
        .uri("/api/generate")
        .contentType(MediaType.APPLICATION_JSON)
        .body(new OllamaUnloadRequest(model))
        .retrieve()
        .toBodilessEntity();
  }
}
