package dev.localllm.harness.infrastructure.out.routing;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.model.AgentEngineRequest;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.out.AgentEnginePort;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;
import dev.localllm.harness.application.port.out.ToolGateway;
import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * Runs a turn in the engine of the provider named in the request; cancellation goes to the
 * engine running the turn of the session, even if its provider has been replaced in the
 * meantime.
 */
@Component
public class RoutingAgentEngineAdapter implements AgentEnginePort {

  private final LlmProviderRegistry registry;
  private final Map<SessionId, AgentEnginePort> running = new ConcurrentHashMap<>();

  /**
   * Creates the adapter.
   *
   * @param registry provider adapters
   */
  public RoutingAgentEngineAdapter(LlmProviderRegistry registry) {
    this.registry = registry;
  }

  @Override
  public ChatCompletion runTurn(AgentEngineRequest request, ToolGateway tools,
      TurnOutputPort output) {
    return registry.withAvailable(request.provider(), provider -> {
      AgentEnginePort engine = engineOf(provider);
      running.put(request.sessionId(), engine);
      try {
        return engine.runTurn(request, tools, output);
      } finally {
        running.remove(request.sessionId(), engine);
      }
    });
  }

  @Override
  public void cancel(SessionId sessionId) {
    AgentEnginePort engine = running.get(sessionId);
    if (engine != null) {
      engine.cancel(sessionId);
    }
  }

  @Override
  public void close(SessionId sessionId) {
    registry.all().forEach(provider ->
        provider.agentEngine().ifPresent(engine -> engine.close(sessionId)));
  }

  private static AgentEnginePort engineOf(LlmProviderAdapters provider) {
    return provider.agentEngine().orElseThrow(() ->
        new ProviderUnavailableException(provider.provider(), provider.kind()));
  }
}
