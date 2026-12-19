package dev.localllm.harness.infrastructure.in.cli;

import java.net.URI;
import java.util.List;
import java.util.Map;

import dev.localllm.harness.application.dto.result.ProviderDefinitionResult;
import dev.localllm.harness.application.dto.result.ProviderModelResult;
import dev.localllm.harness.application.dto.result.ProviderOverridesResult;
import dev.localllm.harness.application.dto.result.ProviderOptionChoiceResult;
import dev.localllm.harness.application.dto.result.ProviderOptionResult;
import dev.localllm.harness.application.dto.result.ProviderPresetResult;
import dev.localllm.harness.application.dto.result.ProviderSummaryResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.model.ProviderOptionType;
import dev.localllm.harness.application.model.ProviderSource;

/**
 * Provider configurations and presets for the CLI tests.
 */
final class ProviderCliFixtures {

  static final ProviderId OLLAMA = ProviderId.OLLAMA;
  static final ProviderId WORK = ProviderId.of("work-deepseek");

  static final ProviderPresetResult OLLAMA_PRESET = new ProviderPresetResult("ollama", "Ollama",
      ProviderKind.OLLAMA, URI.create("http://localhost:11434"), null, false, null, List.of(),
      List.of());
  static final ProviderPresetResult DEEPSEEK_PRESET = new ProviderPresetResult("deepseek",
      "DeepSeek", ProviderKind.OPENAI_COMPATIBLE, URI.create("https://api.deepseek.com"),
      "deepseek-v4-pro", true, URI.create("https://platform.deepseek.com/api_keys"), List.of(),
      List.of());
  static final ProviderPresetResult CUSTOM_PRESET = new ProviderPresetResult("openai-compatible",
      "Свой OpenAI-совместимый", ProviderKind.OPENAI_COMPATIBLE, null, null, false, null,
      List.of(), List.of());
  static final ProviderPresetResult CLAUDE_CODE_PRESET = new ProviderPresetResult("claude-code",
      "Claude Code", ProviderKind.CLAUDE_CODE, URI.create("https://api.anthropic.com"), "opus",
      false, null, List.of(), List.of(
          new ProviderOptionResult("executable", ProviderOptionType.TEXT, List.of(), null),
          new ProviderOptionResult("auth", ProviderOptionType.CHOICE, List.of(
              new ProviderOptionChoiceResult("subscription", false),
              new ProviderOptionChoiceResult("api-key", true)), "subscription"),
          new ProviderOptionResult("effort", ProviderOptionType.CHOICE, List.of(
              new ProviderOptionChoiceResult("low", false),
              new ProviderOptionChoiceResult("high", false)), null)));
  static final List<ProviderPresetResult> PRESETS =
      List.of(OLLAMA_PRESET, DEEPSEEK_PRESET, CUSTOM_PRESET, CLAUDE_CODE_PRESET);

  private ProviderCliFixtures() {
  }

  static ProviderDefinitionResult ollama() {
    return new ProviderDefinitionResult(OLLAMA, "Ollama", ProviderKind.OLLAMA, null,
        URI.create("http://localhost:11434"), "qwen3.5:27b", List.of(), Map.of(), null,
        Map.of(), ProviderSource.ENVIRONMENT, false, "", null);
  }

  static ProviderDefinitionResult work() {
    return new ProviderDefinitionResult(WORK, "Work DeepSeek", ProviderKind.OPENAI_COMPATIBLE,
        "deepseek", URI.create("https://api.deepseek.com"), "deepseek-v4-pro",
        List.of(new ProviderModelResult("deepseek-v4-pro", 1_048_576, true),
            new ProviderModelResult("own-model", 32_768, false)),
        Map.of("X-Team", "core"), null, Map.of(), ProviderSource.STORED, true, "1234",
        new ProviderOverridesResult("Work DeepSeek", null, null,
            List.of(new ProviderModelResult("own-model", 32_768, false)), Map.of()));
  }

  static List<ProviderSummaryResult> summaries() {
    return List.of(
        new ProviderSummaryResult(OLLAMA, ProviderKind.OLLAMA, "Ollama", true, true,
            "qwen3.5:27b"),
        new ProviderSummaryResult(WORK, ProviderKind.OPENAI_COMPATIBLE, "Work DeepSeek", false,
            false, "deepseek-v4-pro"));
  }
}
