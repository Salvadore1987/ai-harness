package dev.localllm.harness.adapter.ollama.config;

import java.util.Map;

import io.micrometer.observation.ObservationRegistry;
import org.jspecify.annotations.Nullable;
import org.springframework.ai.model.ollama.autoconfigure.OllamaChatProperties;
import org.springframework.ai.model.ollama.autoconfigure.OllamaInitializationProperties;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaEmbeddingOptions;
import org.springframework.ai.ollama.management.ModelManagementOptions;
import org.springframework.ai.ollama.management.PullModelStrategy;
import org.springframework.aot.hint.BindingReflectionHintsRegistrar;
import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.web.client.ResponseErrorHandler;
import org.springframework.web.client.RestClient;
import org.springframework.web.reactive.function.client.WebClient;

import dev.localllm.harness.adapter.ollama.OllamaClients;
import dev.localllm.harness.adapter.ollama.OllamaEmbeddingAdapter;
import dev.localllm.harness.adapter.ollama.OllamaErrorTranslator;
import dev.localllm.harness.adapter.ollama.OllamaPsClient;
import dev.localllm.harness.adapter.ollama.dto.OllamaRunningModels;
import dev.localllm.harness.adapter.ollama.dto.OllamaUnloadRequest;
import dev.localllm.harness.application.model.ProviderId;

/**
 * Binds the Ollama settings, prepares the clients of the Ollama providers and registers the
 * reflection the native image needs for them.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OllamaProperties.class)
@ImportRuntimeHints(OllamaConfig.OllamaNativeHints.class)
public class OllamaConfig {

  /**
   * Builds the clients of every Ollama provider from the beans and settings the Spring AI
   * auto-configuration uses for its own client.
   *
   * @param restClientBuilders blocking HTTP client builder, if configured
   * @param webClientBuilders streaming HTTP client builder, if configured
   * @param responseErrorHandlers error handler of the blocking requests, if configured
   * @param chatProperties chat defaults from {@code spring.ai.ollama.chat.*}
   * @param initProperties model pulling from {@code spring.ai.ollama.init.*}
   * @param observationRegistries observation registry, if configured
   * @param retryTemplates retries of the blocking requests, if configured
   * @return the builder of clients
   */
  @Bean
  public OllamaClients ollamaClients(
      ObjectProvider<RestClient.Builder> restClientBuilders,
      ObjectProvider<WebClient.Builder> webClientBuilders,
      ObjectProvider<ResponseErrorHandler> responseErrorHandlers,
      OllamaChatProperties chatProperties,
      OllamaInitializationProperties initProperties,
      ObjectProvider<ObservationRegistry> observationRegistries,
      ObjectProvider<RetryTemplate> retryTemplates) {
    PullModelStrategy pullStrategy = initProperties.getChat().isInclude()
        ? initProperties.getPullModelStrategy() : PullModelStrategy.NEVER;
    return new OllamaClients(
        restClientBuilders.getIfAvailable(RestClient::builder),
        webClientBuilders.getIfAvailable(WebClient::builder),
        responseErrorHandlers.getIfAvailable(),
        chatProperties::toOptions,
        observationRegistries.getIfUnique(() -> ObservationRegistry.NOOP),
        new ModelManagementOptions(pullStrategy, initProperties.getChat().getAdditionalModels(),
            initProperties.getTimeout(), initProperties.getMaxRetries()),
        retryTemplates.getIfUnique());
  }

  /**
   * Client of {@code /api/ps} of the local server, whose models {@code /ps} and {@code /stop}
   * show and unload.
   *
   * @param restClientBuilder auto-configured HTTP client builder
   * @param properties Ollama settings with the server address
   * @return the client
   */
  @Bean
  public OllamaPsClient ollamaPsClient(
      RestClient.Builder restClientBuilder, OllamaProperties properties) {
    return new OllamaPsClient(restClientBuilder, properties.ollamaBaseUrl());
  }

  /**
   * Translates the failures of the requests to the local server about its loaded models.
   *
   * @param properties Ollama settings with the server address
   * @return the translator naming the provider {@code ollama}
   */
  @Bean
  public OllamaErrorTranslator ollamaErrorTranslator(OllamaProperties properties) {
    return new OllamaErrorTranslator(ProviderId.OLLAMA, properties.ollamaBaseUrl());
  }

  /**
   * Embeds the knowledge base with the embedding model of the local server.
   *
   * @param clients builds the Spring AI clients of a server
   * @param properties Ollama settings with the server address and the embedding model
   * @param errorTranslator translates the failures of the local server
   * @return the embedding port
   */
  @Bean
  public OllamaEmbeddingAdapter ollamaEmbeddingAdapter(OllamaClients clients,
      OllamaProperties properties, OllamaErrorTranslator errorTranslator) {
    OllamaEmbeddingModel model = OllamaEmbeddingModel.builder()
        .ollamaApi(clients.api(properties.ollamaBaseUrl(), Map.of()))
        .options(OllamaEmbeddingOptions.builder()
            .model(properties.knowledge().embeddingModel())
            .build())
        .build();
    return new OllamaEmbeddingAdapter(model, properties.knowledge(), errorTranslator);
  }

  /**
   * Reflection that Spring AOT does not register on its own.
   */
  static class OllamaNativeHints implements RuntimeHintsRegistrar {

    /** Hibernate Validator reads the components of the nested settings records. */
    private static final Class<?>[] VALIDATED_PROPERTIES = {
        OllamaProperties.class,
        OllamaProperties.Context.class,
        OllamaProperties.Knowledge.class,
    };

    @Override
    public void registerHints(RuntimeHints hints, @Nullable ClassLoader classLoader) {
      for (Class<?> type : VALIDATED_PROPERTIES) {
        hints.reflection().registerType(type, MemberCategory.ACCESS_DECLARED_FIELDS,
            MemberCategory.INVOKE_DECLARED_METHODS, MemberCategory.INVOKE_DECLARED_CONSTRUCTORS);
      }
      new BindingReflectionHintsRegistrar()
          .registerReflectionHints(hints.reflection(), OllamaRunningModels.class,
              OllamaUnloadRequest.class);
    }
  }
}
