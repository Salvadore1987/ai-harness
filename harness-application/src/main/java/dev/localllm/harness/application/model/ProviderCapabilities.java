package dev.localllm.harness.application.model;

/**
 * How the harness runs the turns of a provider.
 *
 * @param drivesAgentLoop whether the provider runs the whole turn itself, tool calls included,
 *     through its {@code AgentEnginePort}; otherwise the harness asks the model step by step in
 *     its own loop
 */
public record ProviderCapabilities(boolean drivesAgentLoop) {

  /** A provider the harness asks model request by model request. */
  public static final ProviderCapabilities STANDARD = new ProviderCapabilities(false);

  /** A provider that runs the agent loop itself. */
  public static final ProviderCapabilities AGENT_ENGINE = new ProviderCapabilities(true);
}
