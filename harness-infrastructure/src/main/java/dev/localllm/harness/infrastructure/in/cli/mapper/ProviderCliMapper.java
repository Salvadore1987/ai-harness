package dev.localllm.harness.infrastructure.in.cli.mapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.DeleteProviderCommand;
import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.command.SaveProviderCommand;
import dev.localllm.harness.application.dto.command.TestProviderCommand;
import dev.localllm.harness.application.dto.query.ListProviderDefinitionsCriteria;
import dev.localllm.harness.application.dto.query.ListProviderPresetsCriteria;
import dev.localllm.harness.application.dto.query.ListProvidersCriteria;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderModelResult;
import dev.localllm.harness.application.dto.result.ProviderOverridesResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.infrastructure.in.cli.ProviderOptions;

/**
 * Builds the commands and queries of the provider configuration from the options of
 * {@code harness providers} and the REPL state.
 *
 * <p>A draft starts from the values the user set before, never from the preset values, so that
 * an unchanged value keeps following the preset; the options then replace or add to them.
 */
@Mapper
public interface ProviderCliMapper {

  /**
   * Query for every provider configuration.
   *
   * @return criteria without a filter
   */
  default ListProviderDefinitionsCriteria toAllDefinitionsCriteria() {
    return new ListProviderDefinitionsCriteria(null);
  }

  /**
   * Query for every preset.
   *
   * @return criteria without a filter
   */
  default ListProviderPresetsCriteria toAllPresetsCriteria() {
    return new ListProviderPresetsCriteria(null);
  }

  /**
   * Query for the presets of a protocol.
   *
   * @param kind protocol
   * @return criteria
   */
  default ListProviderPresetsCriteria toPresetsCriteria(ProviderKind kind) {
    return new ListProviderPresetsCriteria(kind);
  }

  /**
   * Query for the providers with their availability.
   *
   * @param activeProvider provider marked as active
   * @return criteria
   */
  @Mapping(target = "activeProvider", source = "activeProvider")
  ListProvidersCriteria toListProvidersCriteria(ProviderId activeProvider);

  /**
   * Command that saves a draft.
   *
   * @param mode whether the provider is new
   * @param draft the configuration
   * @return command
   */
  @Mapping(target = "mode", source = "mode")
  @Mapping(target = "draft", source = "draft")
  SaveProviderCommand toSaveCommand(SaveProviderCommand.Mode mode, ProviderDraft draft);

  /**
   * Command that tries a draft.
   *
   * @param draft the configuration
   * @return command
   */
  @Mapping(target = "draft", source = "draft")
  TestProviderCommand toTestCommand(ProviderDraft draft);

  /**
   * Command that removes a provider.
   *
   * @param provider provider to remove
   * @param activeProvider provider in use, which cannot be removed
   * @return command
   */
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "activeProvider", source = "activeProvider")
  DeleteProviderCommand toDeleteCommand(ProviderId provider, ProviderId activeProvider);

  /**
   * Converts a model of a configuration.
   *
   * @param model model as listed
   * @return model of a draft
   */
  ProviderModel toModel(ProviderModelResult model);

  /**
   * Converts the models of a configuration.
   *
   * @param models models as listed
   * @return models of a draft
   */
  List<ProviderModel> toModels(List<ProviderModelResult> models);

  /**
   * Draft of a new provider: the options, the rest from the preset.
   *
   * @param provider id of the provider
   * @param preset preset id
   * @param options options of the command
   * @param apiKey key entered; {@code null} for none
   * @return draft
   */
  default ProviderDraft toNewDraft(ProviderId provider, String preset, ProviderOptions options,
      @Nullable Secret apiKey) {
    return new ProviderDraft(provider, preset, options.getDisplayName(), options.getBaseUrl(),
        options.getDefaultModel(), withOptions(List.of(), options),
        withOptions(Map.of(), options), options.getFallbackContextLength(),
        options.getKindOptions(), apiKey);
  }

  /**
   * Draft of a stored provider changed by the options.
   *
   * @param definition stored configuration
   * @param options options of the command
   * @param apiKey new key; {@code null} to keep the stored one
   * @return draft
   */
  default ProviderDraft toChangedDraft(ProviderDefinitionResult definition,
      ProviderOptions options, @Nullable Secret apiKey) {
    ProviderDraft stored = toStoredDraft(definition, Objects.requireNonNullElse(
        definition.preset(), ""));
    return new ProviderDraft(stored.provider(), stored.preset(),
        either(options.getDisplayName(), stored.displayName()),
        either(options.getBaseUrl(), stored.baseUrl()),
        either(options.getDefaultModel(), stored.defaultModel()),
        withOptions(stored.models(), options), withOptions(stored.headers(), options),
        either(options.getFallbackContextLength(), stored.fallbackContextLength()),
        kindOptions(stored.options(), options), apiKey);
  }

  /**
   * Draft of a configuration as it is, to try it: the values the user set for a stored
   * provider, all values for a provider of the environment.
   *
   * @param definition the configuration
   * @param preset preset id; for a provider of the environment the preset of its protocol
   * @return draft that keeps the stored key
   */
  default ProviderDraft toStoredDraft(ProviderDefinitionResult definition, String preset) {
    ProviderOverridesResult overrides = definition.overrides();
    if (overrides == null) {
      return new ProviderDraft(definition.provider(), preset, definition.displayName(),
          definition.baseUrl(), definition.defaultModel(), List.of(), definition.headers(),
          definition.fallbackContextLength(), definition.options(), null);
    }
    return new ProviderDraft(definition.provider(), preset, overrides.displayName(),
        overrides.baseUrl(), overrides.defaultModel(), toModels(overrides.models()),
        definition.headers(), definition.fallbackContextLength(), overrides.options(), null);
  }

  private static <T> @Nullable T either(@Nullable T given, @Nullable T stored) {
    return given != null ? given : stored;
  }

  private static List<ProviderModel> withOptions(List<ProviderModel> models,
      ProviderOptions options) {
    Map<String, ProviderModel> byName = new LinkedHashMap<>();
    models.forEach(model -> byName.put(model.name(), model));
    options.getContextLengths().forEach((name, tokens) -> byName.merge(name,
        new ProviderModel(name, tokens, false),
        (old, added) -> new ProviderModel(name, tokens, old.reasoning())));
    options.getReasoningModels().forEach(name -> byName.merge(name,
        new ProviderModel(name, null, true),
        (old, added) -> new ProviderModel(name, old.contextLength(), true)));
    return List.copyOf(byName.values());
  }

  /** Stored values changed by the command; {@code null} keeps them when it changes none. */
  private static @Nullable Map<String, String> kindOptions(
      @Nullable Map<String, String> stored, ProviderOptions options) {
    if (!options.changesKindOptions()) {
      return stored;
    }
    Map<String, String> merged = new LinkedHashMap<>(stored == null ? Map.of() : stored);
    merged.putAll(options.getKindOptions());
    options.getRemovedOptions().forEach(merged::remove);
    return merged;
  }

  private static Map<String, String> withOptions(Map<String, String> headers,
      ProviderOptions options) {
    Map<String, String> merged = new LinkedHashMap<>(headers);
    merged.putAll(options.getHeaders());
    options.getRemovedHeaders().forEach(merged::remove);
    return Map.copyOf(merged);
  }
}
