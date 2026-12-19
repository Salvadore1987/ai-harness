package dev.localllm.harness.adapter.ollama;

import java.util.Map;
import java.util.function.Supplier;

import io.micrometer.observation.ObservationRegistry;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.ollama.management.ModelManagementOptions;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.web.client.ResponseErrorHandler;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Builds the Spring AI clients of one Ollama server the way the auto-configuration builds them
 * for {@code spring.ai.ollama.*}: the same HTTP clients, error handling, retries, chat defaults
 * and model management, but with the address and headers of a provider. Tool calls are executed
 * by the harness, so the tool calling of Spring AI is left at its default.
 */
public class OllamaClients {

  private final RestClient.Builder restClientBuilder;
  private final WebClient.Builder webClientBuilder;
  private final @Nullable ResponseErrorHandler responseErrorHandler;
  private final Supplier<OllamaChatOptions> defaultOptions;
  private final ObservationRegistry observationRegistry;
  private final ModelManagementOptions modelManagement;
  private final @Nullable RetryTemplate retryTemplate;

  /**
   * Creates the builder of clients.
   *
   * @param restClientBuilder blocking HTTP client builder; it is not changed
   * @param webClientBuilder streaming HTTP client builder; it is not changed
   * @param responseErrorHandler error handler of the blocking requests; {@code null} for the
   *     default of Spring AI
   * @param defaultOptions new chat options from {@code spring.ai.ollama.chat.*} on every call
   * @param observationRegistry observations of the chat model
   * @param modelManagement whether models are pulled when a chat model is created
   * @param retryTemplate retries of the blocking requests; {@code null} for the default
   */
  public OllamaClients(RestClient.Builder restClientBuilder, WebClient.Builder webClientBuilder,
      @Nullable ResponseErrorHandler responseErrorHandler,
      Supplier<OllamaChatOptions> defaultOptions, ObservationRegistry observationRegistry,
      ModelManagementOptions modelManagement, @Nullable RetryTemplate retryTemplate) {
    this.restClientBuilder = restClientBuilder;
    this.webClientBuilder = webClientBuilder;
    this.responseErrorHandler = responseErrorHandler;
    this.defaultOptions = defaultOptions;
    this.observationRegistry = observationRegistry;
    this.modelManagement = modelManagement;
    this.retryTemplate = retryTemplate;
  }

  /**
   * Blocking HTTP client builder that sends the headers with every request.
   *
   * @param headers HTTP headers of the provider
   * @return a new builder
   */
  public RestClient.Builder restClient(Map<String, String> headers) {
    return restClientBuilder.clone()
        .defaultHeaders(httpHeaders -> headers.forEach(httpHeaders::set));
  }

  /**
   * REST client of the Ollama API of one server.
   *
   * @param baseUrl address of the server
   * @param headers HTTP headers sent with every request
   * @return the client
   */
  public OllamaApi api(String baseUrl, Map<String, String> headers) {
    OllamaApi.Builder builder = OllamaApi.builder()
        .baseUrl(baseUrl)
        .restClientBuilder(restClient(headers))
        .webClientBuilder(webClientBuilder.clone()
            .defaultHeaders(httpHeaders -> headers.forEach(httpHeaders::set)));
    if (responseErrorHandler != null) {
      builder.responseErrorHandler(responseErrorHandler);
    }
    return builder.build();
  }

  /**
   * Chat client of one server with the chat defaults of the settings.
   *
   * @param api REST client of the server
   * @return a builder of the chat client
   */
  public ChatClient.Builder chatClient(OllamaApi api) {
    OllamaChatModel.Builder builder = OllamaChatModel.builder()
        .ollamaApi(api)
        .options(defaultOptions.get())
        .observationRegistry(observationRegistry)
        .modelManagementOptions(modelManagement);
    if (retryTemplate != null) {
      builder.retryTemplate(retryTemplate);
    }
    return ChatClient.builder(builder.build());
  }
}
