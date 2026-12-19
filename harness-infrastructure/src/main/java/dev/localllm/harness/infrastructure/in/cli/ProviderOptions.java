package dev.localllm.harness.infrastructure.in.cli;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import picocli.CommandLine.Option;

/**
 * Settings of a provider shared by {@code harness providers add} and {@code edit}. An option left
 * out keeps the value of the preset or, when editing, the stored one. The API key is never an
 * option: it is asked for without echo or read from the standard input.
 */
public class ProviderOptions {

  @Option(names = "--name", paramLabel = "NAME", description = "Name for people.")
  private @Nullable String displayName;

  @Option(names = "--base-url", paramLabel = "URL", description = "Address of the API.")
  private @Nullable URI baseUrl;

  @Option(names = "--model", paramLabel = "MODEL", description = "Model of a new session.")
  private @Nullable String defaultModel;

  @Option(names = "--context", paramLabel = "MODEL=TOKENS",
      description = "Context window of a model, if the API does not report it; repeatable.")
  private Map<String, Integer> contextLengths = new LinkedHashMap<>();

  @Option(names = "--reasoning", paramLabel = "MODEL",
      description = "Marks a model as reasoning, so it gets a reasoning effort; repeatable.")
  private List<String> reasoningModels = new ArrayList<>();

  @Option(names = "--header", paramLabel = "NAME=VALUE",
      description = "Additional HTTP header; repeatable.")
  private Map<String, String> headers = new LinkedHashMap<>();

  @Option(names = "--remove-header", paramLabel = "NAME",
      description = "Removes a stored HTTP header; repeatable.")
  private List<String> removedHeaders = new ArrayList<>();

  @Option(names = "--fallback-context-length", paramLabel = "TOKENS",
      description = "Context window of a model nobody reports.")
  private @Nullable Integer fallbackContextLength;

  @Option(names = "--option", paramLabel = "NAME=VALUE",
      description = "Setting of the provider kind, such as auth=api-key or "
          + "executable=/opt/claude/bin/claude for Claude Code; repeatable.")
  private Map<String, String> kindOptions = new LinkedHashMap<>();

  @Option(names = "--remove-option", paramLabel = "NAME",
      description = "Returns a setting of the provider kind to the preset; repeatable.")
  private List<String> removedOptions = new ArrayList<>();

  @Option(names = "--api-key-stdin",
      description = "Read the API key from the first line of the standard input.")
  private boolean apiKeyFromStdin;

  /**
   * Name for people.
   *
   * @return the name; {@code null} if not given
   */
  public @Nullable String getDisplayName() {
    return displayName;
  }

  /**
   * Address of the API.
   *
   * @return the address; {@code null} if not given
   */
  public @Nullable URI getBaseUrl() {
    return baseUrl;
  }

  /**
   * Model of a new session.
   *
   * @return the model; {@code null} if not given
   */
  public @Nullable String getDefaultModel() {
    return defaultModel;
  }

  /**
   * Context windows by model name.
   *
   * @return windows given in the options
   */
  public Map<String, Integer> getContextLengths() {
    return Map.copyOf(contextLengths);
  }

  /**
   * Models marked as reasoning.
   *
   * @return model names
   */
  public List<String> getReasoningModels() {
    return List.copyOf(reasoningModels);
  }

  /**
   * Headers to add or replace.
   *
   * @return headers by name
   */
  public Map<String, String> getHeaders() {
    return Map.copyOf(headers);
  }

  /**
   * Headers to remove.
   *
   * @return header names
   */
  public List<String> getRemovedHeaders() {
    return List.copyOf(removedHeaders);
  }

  /**
   * Context window of an unknown model.
   *
   * @return window in tokens; {@code null} if not given
   */
  public @Nullable Integer getFallbackContextLength() {
    return fallbackContextLength;
  }

  /**
   * Settings of the provider kind given on the command line or entered.
   *
   * @return values by option name, in the order given
   */
  public Map<String, String> getKindOptions() {
    return Collections.unmodifiableMap(new LinkedHashMap<>(kindOptions));
  }

  /**
   * Settings of the provider kind to return to the preset.
   *
   * @return option names
   */
  public List<String> getRemovedOptions() {
    return List.copyOf(removedOptions);
  }

  /**
   * Whether the command changes any setting of the provider kind.
   *
   * @return {@code true} if {@code --option} or {@code --remove-option} is given
   */
  public boolean changesKindOptions() {
    return !kindOptions.isEmpty() || !removedOptions.isEmpty();
  }

  /**
   * Whether the key comes from the standard input.
   *
   * @return {@code true} for {@code --api-key-stdin}
   */
  public boolean isApiKeyFromStdin() {
    return apiKeyFromStdin;
  }

  /**
   * Sets the address asked for interactively.
   *
   * @param baseUrl address of the API
   */
  void setBaseUrl(URI baseUrl) {
    this.baseUrl = baseUrl;
  }

  /**
   * Sets the model asked for interactively.
   *
   * @param defaultModel model of a new session
   */
  void setDefaultModel(String defaultModel) {
    this.defaultModel = defaultModel;
  }

  void putKindOption(String name, String value) {
    kindOptions.put(name, value);
  }
}
