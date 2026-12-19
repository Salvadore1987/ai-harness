package dev.localllm.harness.application.fixture;

import java.net.URI;
import java.util.List;

import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderModel;
import dev.localllm.harness.application.model.ProviderOption;
import dev.localllm.harness.application.model.ProviderOptionChoice;
import dev.localllm.harness.application.model.ProviderOptionType;
import dev.localllm.harness.application.model.ProviderPreset;
import dev.localllm.harness.application.port.out.ProviderPresetPort;

/**
 * Fixed catalog of presets.
 */
public final class FakeProviderPresetPort implements ProviderPresetPort {

  /** Claude API: address and model given, key required. */
  public static final ProviderPreset CLAUDE = new ProviderPreset("anthropic", "Claude API",
      ProviderKind.ANTHROPIC, URI.create("https://api.anthropic.com"), "claude-opus-5-5", true,
      URI.create("https://platform.claude.com/settings/keys"), false,
      List.of(new ProviderModel("claude-opus-5-5", 1_000_000, true)), List.of());

  /** Remote Ollama: the user enters the address and the model, no key. */
  public static final ProviderPreset REMOTE_OLLAMA = new ProviderPreset("ollama-remote",
      "Remote Ollama", ProviderKind.OLLAMA, null, null, false, null, false, List.of(), List.of());

  /**
   * Claude Code: an agent engine with options of its kind; the sign-in mode {@code api-key}
   * requires a key.
   */
  public static final ProviderPreset CLAUDE_CODE = new ProviderPreset("claude-code", "Claude Code",
      ProviderKind.CLAUDE_CODE, URI.create("https://api.anthropic.com"), "opus", false, null,
      false, List.of(new ProviderModel("opus", 1_000_000, true)), List.of(
          ProviderOption.of("executable", ProviderOptionType.TEXT),
          new ProviderOption("auth", ProviderOptionType.CHOICE, List.of(
              new ProviderOptionChoice("subscription", false),
              new ProviderOptionChoice("api-key", true)), "subscription"),
          ProviderOption.of("maxTurns", ProviderOptionType.POSITIVE_INTEGER)));

  private final List<ProviderPreset> presets;

  /**
   * Creates a catalog with the given presets.
   *
   * @param presets presets in the order they are offered
   */
  public FakeProviderPresetPort(ProviderPreset... presets) {
    this.presets = List.of(presets);
  }

  @Override
  public List<ProviderPreset> findAll() {
    return presets;
  }
}
