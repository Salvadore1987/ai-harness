package dev.localllm.harness.adapter.ollama;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.ollama.config.OllamaProperties;
import dev.localllm.harness.adapter.ollama.mapper.ChatResponseSpringAiMapper;
import dev.localllm.harness.adapter.ollama.mapper.ModelInfoOllamaMapper;
import dev.localllm.harness.adapter.ollama.toolcall.ToolCallModeResolver;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.LlmProviderFactory;

/**
 * Creates the Ollama providers: the local server of the environment and any other server the
 * user adds, each with its own address and headers.
 *
 * <p>The provider {@code ollama} of the environment always exists, at
 * {@code harness.ollama-base-url} with the model {@code harness.model}. A provider with a key, such
 * as a server behind an authenticating proxy, sends it as a bearer token.
 * {@code harness.context.num-ctx} is the fallback context window of every Ollama provider.
 */
@Component
public class OllamaProviderFactory implements LlmProviderFactory {

  /** Id of the Ollama preset. */
  public static final String PRESET = "ollama";

  /** Name of Ollama for people. */
  public static final String DISPLAY_NAME = "Ollama";

  private static final URI LOCAL_SERVER = URI.create("http://localhost:11434");

  private final OllamaProperties properties;
  private final OllamaClients clients;
  private final ChatResponseSpringAiMapper responseMapper;
  private final ModelInfoOllamaMapper modelMapper;
  private final ToolCallModeResolver toolCallModes;

  /**
   * Creates the factory.
   *
   * @param properties Ollama settings: the environment provider and the defaults
   * @param clients builds the Spring AI clients of a server
   * @param responseMapper converts streamed responses into chunks
   * @param modelMapper converts Ollama metadata into model descriptions
   * @param toolCallModes how tools are passed to a model and its calls are read
   */
  public OllamaProviderFactory(OllamaProperties properties, OllamaClients clients,
      ChatResponseSpringAiMapper responseMapper, ModelInfoOllamaMapper modelMapper,
      ToolCallModeResolver toolCallModes) {
    this.properties = properties;
    this.clients = clients;
    this.responseMapper = responseMapper;
    this.modelMapper = modelMapper;
    this.toolCallModes = toolCallModes;
  }

  @Override
  public ProviderKind kind() {
    return ProviderKind.OLLAMA;
  }

  /**
   * An Ollama server; the user enters its model, since the installed models differ per server.
   *
   * @return the preset
   */
  @Override
  public List<ProviderPreset> presets() {
    return List.of(new ProviderPreset(PRESET, DISPLAY_NAME, ProviderKind.OLLAMA, LOCAL_SERVER,
        null, false, null, false, List.of(), List.of()));
  }

  @Override
  public Optional<ProviderDefinition> environmentProvider() {
    return Optional.of(new ProviderDefinition(ProviderId.OLLAMA, DISPLAY_NAME,
        ProviderKind.OLLAMA, null, URI.create(properties.ollamaBaseUrl()), properties.model(),
        List.of(), Map.of(), null, Map.of(), ProviderSource.ENVIRONMENT, null));
  }

  @Override
  public Optional<Secret> environmentSecret() {
    return Optional.empty();
  }

  @Override
  public LlmProviderAdapters create(ProviderDefinition definition, Optional<Secret> apiKey) {
    if (definition.kind() != ProviderKind.OLLAMA) {
      throw new IllegalArgumentException(
          "Provider " + definition.provider() + " is not an Ollama provider");
    }
    String baseUrl = withoutTrailingSlash(definition.baseUrl().toString());
    Map<String, String> headers = headers(definition, apiKey);
    OllamaApi api = clients.api(baseUrl, headers);
    OllamaErrorTranslator errorTranslator =
        new OllamaErrorTranslator(definition.provider(), baseUrl);
    Integer ownFallback = definition.fallbackContextLength();
    int fallbackContextLength = ownFallback != null ? ownFallback : properties.context().numCtx();
    return new OllamaProviderAdapters(
        definition,
        new OllamaChatAdapter(clients.chatClient(api), responseMapper, errorTranslator,
            toolCallModes),
        new OllamaModelCatalogAdapter(api, modelMapper, errorTranslator, toolCallModes),
        new OllamaContextBudgetAdapter(new OllamaPsClient(clients.restClient(headers), baseUrl),
            definition.models(), fallbackContextLength));
  }

  private static Map<String, String> headers(
      ProviderDefinition definition, Optional<Secret> apiKey) {
    Map<String, String> headers = new LinkedHashMap<>(definition.headers());
    boolean ownAuthorization = headers.keySet().stream()
        .anyMatch(name -> name.equalsIgnoreCase(HttpHeaders.AUTHORIZATION));
    if (!ownAuthorization) {
      apiKey.ifPresent(key -> headers.put(HttpHeaders.AUTHORIZATION, "Bearer " + key.reveal()));
    }
    return headers;
  }

  private static String withoutTrailingSlash(String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }
}
