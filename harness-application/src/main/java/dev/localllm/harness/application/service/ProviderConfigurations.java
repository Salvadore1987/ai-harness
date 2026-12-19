package dev.localllm.harness.application.service;

import java.net.URI;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.command.ProviderDraft;
import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException;
import dev.localllm.harness.application.exception.InvalidProviderDefinitionException.Problem;
import dev.localllm.harness.application.exception.ProviderNotFoundException;
import dev.localllm.harness.application.exception.ReadOnlyProviderException;
import dev.localllm.harness.application.mapper.ProviderConfigurationMapper;
import dev.localllm.harness.application.model.ProviderDefinition;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderOption;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.model.ProviderSettings;
import dev.localllm.harness.application.model.ProviderSource;
import dev.localllm.harness.application.model.Secret;
import dev.localllm.harness.application.port.out.EnvironmentProvidersPort;
import dev.localllm.harness.application.port.out.ProviderDefinitionPort;
import dev.localllm.harness.application.port.out.ProviderPresetPort;
import dev.localllm.harness.application.port.out.SecretStorePort;

/**
 * Rules of the provider configurations shared by their use cases: which configuration wins when a
 * stored and an environment provider share an id, which key belongs to a provider and what a
 * configuration entered by the user must look like.
 */
public class ProviderConfigurations {

  /** Longest name of a provider. */
  public static final int MAX_DISPLAY_NAME_LENGTH = 64;

  private static final Comparator<ProviderDefinition> BY_KIND_THEN_ID =
      Comparator.comparing(ProviderDefinition::kind)
          .thenComparing(definition -> definition.provider().value());

  // Token characters of RFC 9110, section 5.6.2.
  private static final Pattern HEADER_NAME = Pattern.compile("[!#$%&'*+.^_`|~0-9A-Za-z-]+");

  private final ProviderDefinitionPort definitionPort;
  private final EnvironmentProvidersPort environmentPort;
  private final SecretStorePort secretStorePort;
  private final ProviderPresetPort presetPort;
  private final ProviderConfigurationMapper mapper;

  /**
   * Creates the rules.
   *
   * @param definitionPort stored providers
   * @param environmentPort providers of the environment
   * @param secretStorePort keys of the stored providers
   * @param presetPort presets
   * @param mapper builds configurations and their descriptions
   */
  public ProviderConfigurations(ProviderDefinitionPort definitionPort,
      EnvironmentProvidersPort environmentPort, SecretStorePort secretStorePort,
      ProviderPresetPort presetPort, ProviderConfigurationMapper mapper) {
    this.definitionPort = definitionPort;
    this.environmentPort = environmentPort;
    this.secretStorePort = secretStorePort;
    this.presetPort = presetPort;
    this.mapper = mapper;
  }

  /**
   * Lists the providers in effect: the stored ones and those of the environment whose id no
   * stored provider takes. A stored provider whose preset this harness does not have, or whose
   * values no longer make a complete configuration, is left out.
   *
   * @return configurations ordered by kind, then by id
   */
  public List<ProviderDefinition> all() {
    Map<ProviderId, ProviderDefinition> byId = new LinkedHashMap<>();
    environmentPort.findAll().forEach(definition -> byId.put(definition.provider(), definition));
    definitionPort.findAll().forEach(settings -> resolvable(settings)
        .ifPresent(definition -> byId.put(definition.provider(), definition)));
    return byId.values().stream().sorted(BY_KIND_THEN_ID).toList();
  }

  /**
   * Looks up the provider in effect with an id.
   *
   * @param provider id of the provider
   * @return the stored provider, else the environment one; empty if there is none or the stored
   *     one cannot be completed from its preset
   */
  public Optional<ProviderDefinition> find(ProviderId provider) {
    Optional<ProviderSettings> stored = definitionPort.find(provider);
    if (stored.isPresent()) {
      return resolvable(stored.get());
    }
    return environmentPort.findAll().stream()
        .filter(definition -> definition.provider().equals(provider))
        .findFirst();
  }

  /**
   * Reads the key of a provider from where its configuration comes from: the secret store for a
   * stored provider, the environment for an environment one.
   *
   * @param definition the provider
   * @return the key, empty if none is configured
   */
  public Optional<Secret> secret(ProviderDefinition definition) {
    return definition.source() == ProviderSource.STORED
        ? secretStorePort.find(definition.provider())
        : environmentPort.findSecret(definition.provider());
  }

  /**
   * Describes a configuration with whether it has a key, never the key itself.
   *
   * @param definition the provider
   * @return the description
   */
  public ProviderDefinitionResult describe(ProviderDefinition definition) {
    Optional<Secret> key = secret(definition);
    return mapper.toDefinitionResult(
        definition, key.isPresent(), key.map(Secret::hint).orElse(""));
  }

  /**
   * Explains why a provider is not among the stored ones.
   *
   * @param provider id of the provider
   * @return read-only if it comes from the environment, not found otherwise
   */
  public HarnessException notStored(ProviderId provider) {
    return inEnvironment(provider)
        ? new ReadOnlyProviderException(provider)
        : new ProviderNotFoundException(provider);
  }

  /**
   * Whether the environment has a provider with this id.
   *
   * @param provider id of the provider
   * @return {@code true} if an environment provider has the id
   */
  public boolean inEnvironment(ProviderId provider) {
    return environmentPort.findAll().stream()
        .anyMatch(definition -> definition.provider().equals(provider));
  }

  /**
   * Takes and checks the values the user entered for a stored provider.
   *
   * <p>A field left {@code null} follows the preset; a blank one is an error, so the transport
   * passes an empty input as {@code null}. A value equal to that of the preset is not kept, so it
   * follows the preset from now on.
   *
   * @param draft configuration as entered
   * @return the values that differ from the preset
   * @throws InvalidProviderDefinitionException if the preset is unknown or a field is wrong
   */
  public ProviderSettings settings(ProviderDraft draft) {
    ProviderSettings entered = mapper.toSettings(draft);
    ProviderSettings settings = new ProviderSettings(entered.provider(), entered.preset(),
        entered.displayName(), entered.baseUrl(), entered.defaultModel(), entered.models(),
        entered.headers(), entered.fallbackContextLength(), options(draft));
    ProviderPreset preset = preset(settings.preset());
    check(resolve(settings, preset));
    checkModels(settings.models());
    checkOptions(settings.options(), preset);
    return preset.ownValuesOf(settings);
  }

  /**
   * Option values of a draft: those entered, or those of the stored provider of the same preset
   * when the draft has none, so that a transport that does not know the options of a kind keeps
   * them.
   */
  private Map<String, String> options(ProviderDraft draft) {
    Map<String, String> entered = draft.options();
    if (entered != null) {
      return entered;
    }
    return definitionPort.find(draft.provider())
        .filter(stored -> stored.preset().equals(draft.preset()))
        .map(ProviderSettings::options)
        .orElse(Map.of());
  }

  /**
   * Completes stored settings with the values of their preset.
   *
   * @param settings values set by the user
   * @return the provider in effect
   * @throws InvalidProviderDefinitionException if the preset is unknown or a required value is
   *     neither set nor given by the preset
   */
  public ProviderDefinition resolve(ProviderSettings settings) {
    return resolve(settings, preset(settings.preset()));
  }

  private Optional<ProviderDefinition> resolvable(ProviderSettings settings) {
    try {
      return Optional.of(resolve(settings));
    } catch (InvalidProviderDefinitionException e) {
      return Optional.empty();
    }
  }

  private ProviderDefinition resolve(ProviderSettings settings, ProviderPreset preset) {
    if (settings.baseUrl() == null && preset.baseUrl() == null) {
      throw new InvalidProviderDefinitionException(Problem.BASE_URL, "the address is required");
    }
    if (settings.defaultModel() == null && preset.defaultModel() == null) {
      throw new InvalidProviderDefinitionException(
          Problem.DEFAULT_MODEL, "the default model is required");
    }
    return mapper.toDefinition(settings, preset);
  }

  /**
   * Checks that a provider whose preset, or a chosen option value, requires a key has one.
   *
   * @param definition the provider
   * @param key the key it will use; {@code null} if none
   * @throws InvalidProviderDefinitionException if the key is required and missing
   */
  public void requireKey(ProviderDefinition definition, @Nullable Secret key) {
    String presetId = definition.preset();
    if (key == null && presetId != null
        && preset(presetId).keyRequired(definition.options())) {
      throw new InvalidProviderDefinitionException(
          Problem.KEY_REQUIRED, "provider " + definition.provider() + " needs an API key");
    }
  }

  /**
   * Finds a preset.
   *
   * @param id id of the preset
   * @return the preset
   * @throws InvalidProviderDefinitionException if there is no such preset
   */
  public ProviderPreset preset(String id) {
    return presetPort.find(id).orElseThrow(() ->
        new InvalidProviderDefinitionException(Problem.UNKNOWN_PRESET, id));
  }

  private static void check(ProviderDefinition definition) {
    checkDisplayName(definition.displayName());
    if (definition.defaultModel().isEmpty()) {
      throw new InvalidProviderDefinitionException(
          Problem.DEFAULT_MODEL, "the default model is blank");
    }
    checkBaseUrl(definition.baseUrl());
    checkHeaders(definition.headers());
    Integer fallback = definition.fallbackContextLength();
    if (fallback != null && fallback <= 0) {
      throw new InvalidProviderDefinitionException(
          Problem.CONTEXT_LENGTH, "the context window must be positive: " + fallback);
    }
  }

  private static void checkDisplayName(String displayName) {
    if (displayName.isEmpty() || displayName.length() > MAX_DISPLAY_NAME_LENGTH) {
      throw new InvalidProviderDefinitionException(Problem.DISPLAY_NAME,
          "the name must have 1 to " + MAX_DISPLAY_NAME_LENGTH + " characters");
    }
  }

  private static void checkBaseUrl(URI baseUrl) {
    String scheme = baseUrl.getScheme() == null ? "" : baseUrl.getScheme().toLowerCase(Locale.ROOT);
    if (!baseUrl.isAbsolute() || baseUrl.getHost() == null
        || !(scheme.equals("http") || scheme.equals("https"))) {
      throw new InvalidProviderDefinitionException(
          Problem.BASE_URL, "not an http(s) address: " + baseUrl);
    }
  }

  private static void checkModels(List<ProviderModel> models) {
    Set<String> names = new HashSet<>();
    for (ProviderModel model : models) {
      if (model.name().isBlank()) {
        throw new InvalidProviderDefinitionException(Problem.MODELS, "a model has no name");
      }
      if (!names.add(model.name())) {
        throw new InvalidProviderDefinitionException(
            Problem.MODELS, "model " + model.name() + " is listed twice");
      }
      Integer contextLength = model.contextLength();
      if (contextLength != null && contextLength <= 0) {
        throw new InvalidProviderDefinitionException(Problem.MODELS,
            "the context window of " + model.name() + " must be positive: " + contextLength);
      }
    }
  }

  private static void checkOptions(Map<String, String> values, ProviderPreset preset) {
    values.forEach((name, value) -> {
      ProviderOption option = preset.option(name).orElseThrow(() ->
          new InvalidProviderDefinitionException(Problem.OPTIONS,
              "preset " + preset.id() + " has no option " + name));
      if (!option.accepts(value)) {
        throw new InvalidProviderDefinitionException(Problem.OPTIONS,
            "option " + name + " does not take the value " + value);
      }
    });
  }

  private static void checkHeaders(Map<String, String> headers) {
    headers.forEach((name, value) -> {
      if (!HEADER_NAME.matcher(name).matches()) {
        throw new InvalidProviderDefinitionException(
            Problem.HEADERS, "invalid header name: " + name);
      }
      if (value.chars().anyMatch(ch -> ch == '\r' || ch == '\n' || ch == 0)) {
        throw new InvalidProviderDefinitionException(
            Problem.HEADERS, "header " + name + " has a line break in its value");
      }
    });
  }
}
