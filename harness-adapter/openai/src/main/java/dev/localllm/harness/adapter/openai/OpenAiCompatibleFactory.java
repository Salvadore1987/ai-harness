package dev.localllm.harness.adapter.openai;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.openai.config.OpenAiProperties;
import dev.localllm.harness.adapter.openai.mapper.ChatMessageOpenAiMapper;
import dev.localllm.harness.adapter.openai.mapper.ModelInfoOpenAiMapper;
import dev.localllm.harness.adapter.openai.mapper.ToolSpecOpenAiMapper;
import dev.localllm.harness.adapter.openai.mapper.UsageOpenAiMapper;
import dev.localllm.harness.adapter.openai.toolcall.ToolArgumentsValidator;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.LlmProviderFactory;

/**
 * Creates the OpenAI-compatible providers: each with its own client, key, address and headers.
 *
 * <p>There is no such provider in the environment: they are all added in the application. The
 * settings {@code harness.openai.*} give every one of them its output limit, reasoning effort and
 * fallback context window. How the output limit is named, {@code max_tokens} or
 * {@code max_completion_tokens}, and whether a key is required come from the preset.
 */
@Component
public class OpenAiCompatibleFactory implements LlmProviderFactory {

  /** Id of the preset for any OpenAI-compatible API, whose address the user enters. */
  public static final String CUSTOM_PRESET = "openai-compatible";

  /** Name of the custom preset for people. */
  public static final String CUSTOM_DISPLAY_NAME = "OpenAI-совместимый API";

  /** Key sent to an API that needs none: the SDK always sends a bearer token. */
  private static final String NO_KEY = "none";

  private final OpenAiProperties properties;
  private final ChatMessageOpenAiMapper messageMapper;
  private final ToolSpecOpenAiMapper toolMapper;
  private final UsageOpenAiMapper usageMapper;
  private final ModelInfoOpenAiMapper modelMapper;
  private final ToolArgumentsValidator toolArgumentsValidator;

  /**
   * Creates the factory.
   *
   * @param properties defaults of every OpenAI-compatible provider
   * @param messageMapper converts the history into request messages
   * @param toolMapper converts the offered tools
   * @param usageMapper converts the token counters
   * @param modelMapper converts API models into model descriptions
   * @param toolArgumentsValidator checks tool arguments against their schema
   */
  public OpenAiCompatibleFactory(
      OpenAiProperties properties,
      ChatMessageOpenAiMapper messageMapper,
      ToolSpecOpenAiMapper toolMapper,
      UsageOpenAiMapper usageMapper,
      ModelInfoOpenAiMapper modelMapper,
      ToolArgumentsValidator toolArgumentsValidator) {
    this.properties = properties;
    this.messageMapper = messageMapper;
    this.toolMapper = toolMapper;
    this.usageMapper = usageMapper;
    this.modelMapper = modelMapper;
    this.toolArgumentsValidator = toolArgumentsValidator;
  }

  @Override
  public ProviderKind kind() {
    return ProviderKind.OPENAI_COMPATIBLE;
  }

  @Override
  public List<ProviderPreset> presets() {
    return List.of(new ProviderPreset(CUSTOM_PRESET, CUSTOM_DISPLAY_NAME,
        ProviderKind.OPENAI_COMPATIBLE, null, null, false, null, false, List.of()));
  }

  @Override
  public Optional<ProviderDefinition> environmentProvider() {
    return Optional.empty();
  }

  @Override
  public Optional<Secret> environmentSecret() {
    return Optional.empty();
  }

  @Override
  public LlmProviderAdapters create(ProviderDefinition definition, Optional<Secret> apiKey) {
    if (definition.kind() != ProviderKind.OPENAI_COMPATIBLE) {
      throw new IllegalArgumentException(
          "Provider " + definition.provider() + " is not an OpenAI-compatible provider");
    }
    Optional<ProviderPreset> preset = presets().stream()
        .filter(candidate -> candidate.id().equals(definition.preset()))
        .findFirst();
    boolean keyRequired = preset.map(ProviderPreset::keyRequired).orElse(true);
    OpenAIClient client = client(definition, apiKey);
    OpenAiErrorTranslator errorTranslator =
        new OpenAiErrorTranslator(definition.provider(), definition.baseUrl().toString());
    int fallbackContextLength = Objects.requireNonNullElse(
        definition.fallbackContextLength(), properties.fallbackContextLength());
    return new OpenAiProviderAdapters(
        definition,
        apiKey.isPresent() || !keyRequired,
        client,
        new OpenAiChatAdapter(definition.provider(), client, properties,
            preset.map(ProviderPreset::maxCompletionTokens).orElse(false), definition.models(),
            messageMapper, toolMapper, usageMapper, toolArgumentsValidator, errorTranslator),
        new OpenAiModelCatalogAdapter(client, definition.models(), definition.defaultModel(),
            modelMapper, errorTranslator),
        new OpenAiContextBudgetAdapter(client, modelMapper, definition.models(),
            fallbackContextLength));
  }

  /**
   * Client of one provider. It is built from the configuration only, not from the environment of
   * the SDK ({@code OPENAI_API_KEY}, {@code OPENAI_BASE_URL}), so a provider never borrows a key.
   */
  private static OpenAIClient client(ProviderDefinition definition, Optional<Secret> apiKey) {
    OpenAIOkHttpClient.Builder builder = OpenAIOkHttpClient.builder()
        .apiKey(apiKey.map(Secret::reveal).orElse(NO_KEY))
        .baseUrl(definition.baseUrl().toString());
    definition.headers().forEach(builder::putHeader);
    return builder.build();
  }
}
