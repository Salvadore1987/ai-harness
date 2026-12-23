package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.jspecify.annotations.Nullable;
import picocli.CommandLine.ITypeConverter;
import picocli.CommandLine.Option;
import picocli.CommandLine.TypeConversionException;

/**
 * Fields of an agent shared by {@code harness agents add} and {@code edit}. An option left out
 * keeps the value of the file.
 */
public class AgentOptions {

  @Option(names = "--description", paramLabel = "TEXT",
      description = "When to use the agent; the model chooses by it.")
  private @Nullable String description;

  @Option(names = "--provider", paramLabel = "ID", description = "Provider of the agent.")
  private @Nullable String provider;

  @Option(names = "--model", paramLabel = "MODEL", description = "Model of the provider.")
  private @Nullable String model;

  @Option(names = "--skills", paramLabel = "NAMES",
      description = "Skills put into the prompt, separated by commas; \"\" removes them.")
  private @Nullable String skills;

  // Two options: picocli refuses a negatable one that may be left unset.
  @Option(names = "--thinking", description = "The model thinks before it answers.")
  private boolean thinking;

  @Option(names = "--no-thinking", description = "The model answers without thinking.")
  private boolean noThinking;

  @Option(names = "--prompt-file", paramLabel = "FILE",
      description = "Text file with the role of the agent.")
  private @Nullable Path promptFile;

  @Option(names = "--permission-mode", paramLabel = "MODE",
      converter = PermissionModeConverter.class,
      description = "plan, default, acceptEdits or auto; inherit for the mode of the caller.")
  private @Nullable String permissionMode;

  @Option(names = "--memory", paramLabel = "SCOPE", converter = MemoryConverter.class,
      description = "Own memory of the agent: user, project or none.")
  private @Nullable String memory;

  /**
   * When to use the agent.
   *
   * @return the description; {@code null} if not given
   */
  public @Nullable String getDescription() {
    return description;
  }

  /**
   * Sets a description asked for on the terminal.
   *
   * @param description when to use the agent
   */
  public void setDescription(String description) {
    this.description = description;
  }

  /**
   * Provider of the agent.
   *
   * @return the provider id; {@code null} if not given
   */
  public @Nullable String getProvider() {
    return provider;
  }

  /**
   * Sets a provider asked for on the terminal.
   *
   * @param provider provider id
   */
  public void setProvider(String provider) {
    this.provider = provider;
  }

  /**
   * Model of the provider.
   *
   * @return the model; {@code null} if not given
   */
  public @Nullable String getModel() {
    return model;
  }

  /**
   * Sets a model asked for on the terminal.
   *
   * @param model model of the provider
   */
  public void setModel(String model) {
    this.model = model;
  }

  /**
   * Skills put into the prompt.
   *
   * @return skill names; {@code null} if not given
   */
  public @Nullable List<String> getSkills() {
    return skills == null ? null : Arrays.stream(skills.split(",")).map(String::strip)
        .filter(name -> !name.isEmpty()).toList();
  }

  /**
   * Whether the model thinks before it answers.
   *
   * @return the flag; {@code null} if not given
   */
  public @Nullable Boolean getThinking() {
    if (!thinking && !noThinking) {
      return null;
    }
    return !noThinking;
  }

  /**
   * File with the role.
   *
   * @return the file; {@code null} if not given
   */
  public @Nullable Path getPromptFile() {
    return promptFile;
  }

  /**
   * Permission mode as in an agent file.
   *
   * @return the mode or {@code inherit}; {@code null} if not given
   */
  public @Nullable String getPermissionMode() {
    return permissionMode;
  }

  /**
   * Scope of the memory as in an agent file.
   *
   * @return the scope or {@code none}; {@code null} if not given
   */
  public @Nullable String getMemory() {
    return memory;
  }

  private static String oneOf(String value, String... allowed) {
    if (!List.of(allowed).contains(value)) {
      throw new TypeConversionException(
          "expected one of " + String.join(", ", allowed) + " but was '" + value + "'");
    }
    return value;
  }

  /** Accepts the permission modes of an agent file. */
  static final class PermissionModeConverter implements ITypeConverter<String> {

    @Override
    public String convert(String value) {
      return oneOf(value, "plan", "default", "acceptEdits", "auto", "inherit");
    }
  }

  /** Accepts the memory scopes of an agent file. */
  static final class MemoryConverter implements ITypeConverter<String> {

    @Override
    public String convert(String value) {
      return oneOf(value, "user", "project", "none");
    }
  }
}
