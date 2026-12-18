package dev.localllm.harness.application.mapper;

import java.util.List;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.result.DeletedProviderResult;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.dto.result.ProviderTestResult;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.ProviderTestOutcome;

/**
 * Converts provider configurations, presets and test outcomes between commands, core models and
 * use case results.
 */
@Mapper
public interface ProviderConfigurationMapper {

  /**
   * Builds the configuration of a provider from what the user entered; empty fields take the
   * values of the preset. The API key is not part of it.
   *
   * @param draft configuration as entered
   * @param preset preset the provider is created from
   * @param source where the configuration is kept
   * @return the configuration, not yet checked
   */
  @Mapping(target = "provider", source = "draft.provider")
  @Mapping(target = "displayName", source = "draft.displayName",
      defaultExpression = "java(preset.displayName())")
  @Mapping(target = "kind", source = "preset.kind")
  @Mapping(target = "preset", source = "preset.id")
  @Mapping(target = "baseUrl", source = "draft.baseUrl",
      defaultExpression = "java(preset.baseUrl())")
  @Mapping(target = "defaultModel", source = "draft.defaultModel",
      defaultExpression = "java(preset.defaultModel())")
  @Mapping(target = "models", source = "draft.models")
  @Mapping(target = "headers", source = "draft.headers")
  @Mapping(target = "fallbackContextLength", source = "draft.fallbackContextLength")
  @Mapping(target = "source", source = "source")
  ProviderDefinition toDefinition(
      ProviderDraft draft, ProviderPreset preset, ProviderSource source);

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
  @Mapping(target = "source", source = "definition.source")
  @Mapping(target = "hasKey", source = "hasKey")
  @Mapping(target = "keyHint", source = "keyHint")
  ProviderDefinitionResult toDefinitionResult(
      ProviderDefinition definition, boolean hasKey, String keyHint);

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
