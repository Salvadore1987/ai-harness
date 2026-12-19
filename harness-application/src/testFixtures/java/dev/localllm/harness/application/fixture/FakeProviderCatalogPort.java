package dev.localllm.harness.application.fixture;

import java.util.List;

import dev.localllm.harness.application.model.ProviderCapabilities;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.model.ProviderKind;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;

/**
 * Fixed list of providers.
 */
public final class FakeProviderCatalogPort implements ProviderCatalogPort {

  /** Ollama, available, starting with {@code qwen3.5:27b}. */
  public static final ProviderInfo OLLAMA =
      new ProviderInfo(ProviderId.OLLAMA, ProviderKind.OLLAMA, "Ollama", true, "qwen3.5:27b");

  /** Anthropic, available, starting with {@code claude-opus-5-5}. */
  public static final ProviderInfo ANTHROPIC =
      new ProviderInfo(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC, "Claude API", true,
          "claude-opus-5-5");

  /** Anthropic without an API key. */
  public static final ProviderInfo ANTHROPIC_UNAVAILABLE =
      new ProviderInfo(ProviderId.ANTHROPIC, ProviderKind.ANTHROPIC, "Claude API", false,
          "claude-opus-5-5");

  /** Claude Code: drives the agent loop itself. */
  public static final ProviderInfo CLAUDE_CODE =
      new ProviderInfo(new ProviderId("claude-code"), ProviderKind.CLAUDE_CODE, "Claude Code",
          true, "opus", ProviderCapabilities.AGENT_ENGINE);

  private final List<ProviderInfo> providers;

  /**
   * Creates a catalog with the given providers.
   *
   * @param providers providers in any order
   */
  public FakeProviderCatalogPort(ProviderInfo... providers) {
    this.providers = List.of(providers);
  }

  @Override
  public List<ProviderInfo> listProviders() {
    return providers;
  }
}
