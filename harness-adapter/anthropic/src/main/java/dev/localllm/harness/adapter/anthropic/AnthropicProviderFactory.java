package dev.localllm.harness.adapter.anthropic;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.stereotype.Component;

import dev.localllm.harness.adapter.anthropic.config.AnthropicProperties;
import dev.localllm.harness.adapter.anthropic.mapper.ChatMessageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.ModelInfoAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.ToolSpecAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.mapper.UsageAnthropicMapper;
import dev.localllm.harness.adapter.anthropic.thinking.HistoryAssembler;
import dev.localllm.harness.adapter.anthropic.thinking.StoredTurnCodec;
import dev.localllm.harness.adapter.anthropic.toolcall.ToolInputValidator;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.LlmProviderFactory;

/**
 * Creates the Claude API providers: each with its own client, key, address and headers.
 *
 * <p>The settings {@code harness.anthropic.*} configure the provider {@code anthropic} of the
 * environment, which exists only when {@code ANTHROPIC_API_KEY} is set, and give every Claude
 * provider its output limit, effort and fallback context window.
 */
@Component
public class AnthropicProviderFactory implements LlmProviderFactory {

  /** Id of the Claude API preset. */
  public static final String PRESET = "anthropic";

  /** Name of the Claude API for people. */
  public static final String DISPLAY_NAME = "Claude API";

  private static final URI API_URL = URI.create("https://api.anthropic.com");
  private static final URI KEYS_PAGE = URI.create("https://platform.claude.com/keys/api-keys");
  private static final String PRESET_MODEL = "claude-opus-5-5";
  private static final int CLAUDE_CONTEXT = 1_000_000;

  /** Current Claude models, checked against the model overview of the Claude API on 2026-12-19. */
  private static final List<ProviderModel> PRESET_MODELS = List.of(
      new ProviderModel(PRESET_MODEL, CLAUDE_CONTEXT, true),
      new ProviderModel("claude-fable-5-2", CLAUDE_CONTEXT, true),
      new ProviderModel("claude-sonnet-5-5", CLAUDE_CONTEXT, true),
      new ProviderModel("claude-haiku-5-5", CLAUDE_CONTEXT, true));

  private final AnthropicProperties properties;
  private final ChatMessageAnthropicMapper messageMapper;
  private final ToolSpecAnthropicMapper toolMapper;
  private final UsageAnthropicMapper usageMapper;
  private final ModelInfoAnthropicMapper modelMapper;
  private final ToolInputValidator toolInputValidator;
  private final HistoryAssembler historyAssembler;
  private final StoredTurnCodec storedTurnCodec;

  /**
   * Creates the factory.
   *
   * @param properties Anthropic settings: the environment provider and the defaults
   * @param messageMapper converts the history into request messages
   * @param toolMapper converts the offered tools
   * @param usageMapper converts the token counters
   * @param modelMapper converts API models into model descriptions
   * @param toolInputValidator checks tool inputs against their schema
   * @param historyAssembler builds the request messages with the thinking still valid
   * @param storedTurnCodec stores answers with thinking as provider state
   */
  public AnthropicProviderFactory(
      AnthropicProperties properties,
      ChatMessageAnthropicMapper messageMapper,
      ToolSpecAnthropicMapper toolMapper,
      UsageAnthropicMapper usageMapper,
      ModelInfoAnthropicMapper modelMapper,
      ToolInputValidator toolInputValidator,
      HistoryAssembler historyAssembler,
      StoredTurnCodec storedTurnCodec) {
    this.properties = properties;
    this.messageMapper = messageMapper;
    this.toolMapper = toolMapper;
    this.usageMapper = usageMapper;
    this.modelMapper = modelMapper;
    this.toolInputValidator = toolInputValidator;
    this.historyAssembler = historyAssembler;
    this.storedTurnCodec = storedTurnCodec;
  }

  @Override
  public ProviderKind kind() {
    return ProviderKind.ANTHROPIC;
  }

  @Override
  public List<ProviderPreset> presets() {
    return List.of(new ProviderPreset(PRESET, DISPLAY_NAME, ProviderKind.ANTHROPIC, API_URL,
        PRESET_MODEL, true, KEYS_PAGE, false, PRESET_MODELS, List.of()));
  }

  @Override
  public Optional<ProviderDefinition> environmentProvider() {
    if (properties.apiKey().isBlank()) {
      return Optional.empty();
    }
    return Optional.of(new ProviderDefinition(ProviderId.ANTHROPIC, DISPLAY_NAME,
        ProviderKind.ANTHROPIC, null, URI.create(properties.baseUrl()), properties.model(),
        List.of(), Map.of(), null, Map.of(), ProviderSource.ENVIRONMENT, null));
  }

  @Override
  public Optional<Secret> environmentSecret() {
    return properties.apiKey().isBlank()
        ? Optional.empty() : Optional.of(Secret.of(properties.apiKey()));
  }

  @Override
  public LlmProviderAdapters create(ProviderDefinition definition, Optional<Secret> apiKey) {
    if (definition.kind() != ProviderKind.ANTHROPIC) {
      throw new IllegalArgumentException(
          "Provider " + definition.provider() + " is not a Claude API provider");
    }
    AnthropicClient client = client(definition, apiKey);
    AnthropicErrorTranslator errorTranslator =
        new AnthropicErrorTranslator(definition.provider(), definition.baseUrl().toString());
    Integer ownFallback = definition.fallbackContextLength();
    int fallbackContextLength =
        ownFallback != null ? ownFallback : properties.fallbackContextLength();
    return new AnthropicProviderAdapters(
        definition,
        apiKey.isPresent(),
        client,
        new AnthropicChatAdapter(definition.provider(), client, properties, messageMapper,
            toolMapper, usageMapper, toolInputValidator, errorTranslator, historyAssembler,
            storedTurnCodec),
        new AnthropicModelCatalogAdapter(client, modelMapper, errorTranslator),
        new AnthropicContextBudgetAdapter(client, definition.models(), fallbackContextLength));
  }

  /**
   * Client of one provider. It is built from the configuration only, not from the environment of
   * the SDK, so a provider without a key sends none.
   */
  private static AnthropicClient client(ProviderDefinition definition, Optional<Secret> apiKey) {
    AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
        .apiKey(apiKey.map(Secret::reveal).orElse(""))
        .baseUrl(definition.baseUrl().toString());
    definition.headers().forEach(builder::putHeader);
    return builder.build();
  }
}
