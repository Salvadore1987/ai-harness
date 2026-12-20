package dev.localllm.harness.adapter.ollama.fixture;

import java.net.URI;
import java.util.List;
import java.util.Map;

import io.micrometer.observation.ObservationRegistry;
import org.mapstruct.factory.Mappers;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.ai.ollama.management.ModelManagementOptions;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

import dev.localllm.harness.adapter.ollama.OllamaChatAdapter;
import dev.localllm.harness.adapter.ollama.OllamaClients;
import dev.localllm.harness.adapter.ollama.OllamaContextBudgetAdapter;
import dev.localllm.harness.adapter.ollama.OllamaEmbeddingAdapter;
import dev.localllm.harness.adapter.ollama.OllamaErrorTranslator;
import dev.localllm.harness.adapter.ollama.OllamaModelCatalogAdapter;
import dev.localllm.harness.adapter.ollama.OllamaProviderAdapters;
import dev.localllm.harness.adapter.ollama.OllamaProviderFactory;
import dev.localllm.harness.adapter.ollama.OllamaPsClient;
import dev.localllm.harness.adapter.ollama.config.OllamaProperties;
import dev.localllm.harness.adapter.ollama.config.OllamaProperties.ToolCallModeType;
import dev.localllm.harness.adapter.ollama.mapper.ChatMessageSpringAiMapper;
import dev.localllm.harness.adapter.ollama.mapper.ChatResponseSpringAiMapper;
import dev.localllm.harness.adapter.ollama.mapper.ModelInfoOllamaMapper;
import dev.localllm.harness.adapter.ollama.mapper.ToolCallSpringAiMapper;
import dev.localllm.harness.adapter.ollama.toolcall.NativeToolCallMode;
import dev.localllm.harness.adapter.ollama.toolcall.TextJsonToolCallMode;
import dev.localllm.harness.adapter.ollama.toolcall.ToolBlockParser;
import dev.localllm.harness.adapter.ollama.toolcall.ToolCallModeResolver;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderSource;

/**
 * Builds the Ollama adapters against a given base URL the same way the auto-configuration does.
 */
public final class OllamaTestSupport {

  /** Model the adapters are configured with. */
  public static final String MODEL = "qwen3.5:27b";

  /** Keep-alive the chat model is configured with. */
  public static final String KEEP_ALIVE = "30m";

  private OllamaTestSupport() {
  }

  /**
   * Chat adapter with native tool calling for every model.
   *
   * @param baseUrl Ollama address
   * @return the adapter
   */
  public static OllamaChatAdapter chatAdapter(String baseUrl) {
    return chatAdapter(baseUrl, Map.of());
  }

  /**
   * Chat adapter with the given tool call modes.
   *
   * @param baseUrl Ollama address
   * @param modes tool call mode by model name prefix
   * @return the adapter
   */
  public static OllamaChatAdapter chatAdapter(
      String baseUrl, Map<String, ToolCallModeType> modes) {
    OllamaApi api = OllamaApi.builder().baseUrl(baseUrl).build();
    OllamaChatModel chatModel = OllamaChatModel.builder()
        .ollamaApi(api)
        .options(defaultOptions())
        .build();
    return new OllamaChatAdapter(
        ChatClient.builder(chatModel),
        Mappers.getMapper(ChatResponseSpringAiMapper.class),
        translator(baseUrl),
        toolCallModes(modes));
  }

  /**
   * Model catalog adapter with {@code codellama} in the text tool call mode.
   *
   * @param baseUrl Ollama address
   * @return the adapter
   */
  public static OllamaModelCatalogAdapter catalogAdapter(String baseUrl) {
    return new OllamaModelCatalogAdapter(
        OllamaApi.builder().baseUrl(baseUrl).build(),
        Mappers.getMapper(ModelInfoOllamaMapper.class),
        translator(baseUrl),
        toolCallModes(Map.of("codellama", ToolCallModeType.TEXT_JSON)));
  }

  /**
   * Embedding adapter of the given settings.
   *
   * @param baseUrl Ollama address
   * @param settings embedding model, batch size, prefix and instruction
   * @return the adapter
   */
  public static OllamaEmbeddingAdapter embeddingAdapter(
      String baseUrl, OllamaProperties.Knowledge settings) {
    OllamaEmbeddingModel model = OllamaEmbeddingModel.builder()
        .ollamaApi(OllamaApi.builder().baseUrl(baseUrl).build())
        .options(OllamaEmbeddingOptions.builder().model(settings.embeddingModel()).build())
        .build();
    return new OllamaEmbeddingAdapter(model, settings, translator(baseUrl));
  }

  /**
   * Provider adapters over the given chat adapter, as the Ollama module registers them.
   *
   * @param chatAdapter chat adapter to use
   * @param baseUrl Ollama address of the catalog and the context window
   * @return the provider adapters
   */
  public static OllamaProviderAdapters providerAdapters(
      OllamaChatAdapter chatAdapter, String baseUrl) {
    return new OllamaProviderAdapters(definition(baseUrl), chatAdapter, catalogAdapter(baseUrl),
        new OllamaContextBudgetAdapter(new OllamaPsClient(RestClient.builder(), baseUrl),
            List.of(), OllamaTestProperties.NUM_CTX));
  }

  /**
   * The provider {@code ollama} of the environment at the given address.
   *
   * @param baseUrl Ollama address
   * @return its configuration
   */
  public static ProviderDefinition definition(String baseUrl) {
    return new ProviderDefinition(ProviderId.OLLAMA, OllamaProviderFactory.DISPLAY_NAME,
        ProviderKind.OLLAMA, null, URI.create(baseUrl), MODEL, List.of(), Map.of(), null,
        Map.of(), ProviderSource.ENVIRONMENT, null);
  }

  /**
   * Factory of the Ollama providers whose environment server is at the given address, with the
   * chat defaults of the tests.
   *
   * @param baseUrl address of the environment server
   * @return the factory
   */
  public static OllamaProviderFactory factory(String baseUrl) {
    OllamaClients clients = new OllamaClients(RestClient.builder(), WebClient.builder(), null,
        OllamaTestSupport::defaultOptions, ObservationRegistry.NOOP,
        ModelManagementOptions.defaults(), null);
    return new OllamaProviderFactory(OllamaTestProperties.create(baseUrl), clients,
        Mappers.getMapper(ChatResponseSpringAiMapper.class),
        Mappers.getMapper(ModelInfoOllamaMapper.class),
        toolCallModes(Map.of("codellama", ToolCallModeType.TEXT_JSON)));
  }

  private static OllamaChatOptions defaultOptions() {
    return OllamaChatOptions.builder()
        .model(MODEL)
        .numCtx(OllamaTestProperties.NUM_CTX)
        .keepAlive(KEEP_ALIVE)
        .build();
  }

  /**
   * Tool call mode resolver with native calling as the default.
   *
   * @param modes tool call mode by model name prefix
   * @return the resolver
   */
  public static ToolCallModeResolver toolCallModes(Map<String, ToolCallModeType> modes) {
    ChatMessageSpringAiMapper messageMapper = Mappers.getMapper(ChatMessageSpringAiMapper.class);
    return new ToolCallModeResolver(
        OllamaTestProperties.create("http://localhost:11434", modes, ToolCallModeType.NATIVE),
        new NativeToolCallMode(messageMapper, Mappers.getMapper(ToolCallSpringAiMapper.class)),
        new TextJsonToolCallMode(messageMapper, new ToolBlockParser()));
  }

  /**
   * Error translator reporting the given address.
   *
   * @param baseUrl Ollama address
   * @return the translator
   */
  public static OllamaErrorTranslator translator(String baseUrl) {
    return new OllamaErrorTranslator(ProviderId.OLLAMA, baseUrl);
  }
}
