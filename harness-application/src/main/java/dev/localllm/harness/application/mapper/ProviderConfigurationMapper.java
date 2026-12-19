package dev.localllm.harness.application.mapper;

import java.util.List;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.result.DeletedProviderResult;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderOverridesResult;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.dto.result.ProviderTestResult;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.application.model.ProviderTestOutcome;

/**
 * Converts provider configurations, presets and test outcomes between commands, core models and
 * use case results.
 */
@Mapper
public interface ProviderConfigurationMapper {

  /**
   * Takes the values the user entered for a stored provider; the API key is not part of them.
   *
   * @param draft configuration as entered
   * @return the settings, not yet checked, without option values: a draft without them keeps
   *     those of the stored provider, which only the caller knows
   */
  @Mapping(target = "options", ignore = true)
  ProviderSettings toSettings(ProviderDraft draft);

  /**
   * Completes the settings of a stored provider with the values of its preset.
   *
   * @param settings values set by the user
   * @param preset preset of the provider
   * @return the provider in effect, not yet checked
   */
  @Mapping(target = "provider", source = "settings.provider")
  @Mapping(target = "displayName", source = "settings.displayName",
      defaultExpression = "java(preset.displayName())")
  @Mapping(target = "kind", source = "preset.kind")
  @Mapping(target = "preset", source = "preset.id")
  @Mapping(target = "baseUrl", source = "settings.baseUrl",
      defaultExpression = "java(preset.baseUrl())")
  @Mapping(target = "defaultModel", source = "settings.defaultModel",
      defaultExpression = "java(preset.defaultModel())")
  @Mapping(target = "models", expression = "java(preset.modelsWith(settings.models()))")
  @Mapping(target = "headers", source = "settings.headers")
  @Mapping(target = "fallbackContextLength", source = "settings.fallbackContextLength")
  @Mapping(target = "options", expression = "java(preset.optionsWith(settings.options()))")
  @Mapping(target = "source", constant = "STORED")
  @Mapping(target = "settings", source = "settings")
  ProviderDefinition toDefinition(ProviderSettings settings, ProviderPreset preset);

  /**
   * Describes a configuration without its key.
   *
   * @param definition the configuration
   * @param hasKey whether a key is configured
   * @param keyHint last characters of the key, empty if none
   * @return the description
   */
  @Mapping(target = "provider", source = "definition.provider")
  @Mapping(target = "displayName", source = "definition.displayName")
  @Mapping(target = "kind", source = "definition.kind")
  @Mapping(target = "preset", source = "definition.preset")
  @Mapping(target = "baseUrl", source = "definition.baseUrl")
  @Mapping(target = "defaultModel", source = "definition.defaultModel")
  @Mapping(target = "models", source = "definition.models")
  @Mapping(target = "headers", source = "definition.headers")
  @Mapping(target = "fallbackContextLength", source = "definition.fallbackContextLength")
  @Mapping(target = "options", source = "definition.options")
  @Mapping(target = "source", source = "definition.source")
  @Mapping(target = "hasKey", source = "hasKey")
  @Mapping(target = "keyHint", source = "keyHint")
  @Mapping(target = "overrides", source = "definition.settings")
  ProviderDefinitionResult toDefinitionResult(
      ProviderDefinition definition, boolean hasKey, String keyHint);

  /**
   * Describes the values the user set.
   *
   * @param settings stored settings
   * @return the own values
   */
  ProviderOverridesResult toOverridesResult(ProviderSettings settings);

  /**
   * Describes the presets.
   *
   * @param presets presets in their order
   * @return descriptions in the same order
   */
  List<ProviderPresetResult> toPresetResults(List<ProviderPreset> presets);

  /**
   * Describes the outcome of trying a provider.
   *
   * @param provider the provider tried
   * @param outcome models and answer
   * @return the result
   */
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "models", source = "outcome.models")
  @Mapping(target = "reply", source = "outcome.reply")
  ProviderTestResult toTestResult(ProviderId provider, ProviderTestOutcome outcome);

  /**
   * Describes a removed provider.
   *
   * @param provider the removed provider
   * @param environmentRestored whether an environment provider with the same id is used again
   * @return the result
   */
  @Mapping(target = "provider", source = "provider")
  @Mapping(target = "environmentRestored", source = "environmentRestored")
  DeletedProviderResult toDeletedResult(ProviderId provider, boolean environmentRestored);
}
