package dev.localllm.harness.application.model;

/**
 * Protocol an LLM provider speaks; each kind is served by one provider module, so the set is
 * fixed when the harness is built, while providers of a kind are configured at runtime.
 */
public enum ProviderKind {
  /** Local models served by Ollama. */
  OLLAMA,
  /** Claude models of the Anthropic Messages API. */
  ANTHROPIC,
  /**
   * APIs that speak the OpenAI Chat Completions protocol: OpenAI, Gemini, Grok, Kimi, DeepSeek,
   * OpenRouter, a local vLLM and others.
   */
  OPENAI_COMPATIBLE,
  /**
   * Claude Code CLI ({@code claude}) running the whole agent turn itself and calling the harness
   * tools through the MCP server of the harness.
   */
  CLAUDE_CODE
}
