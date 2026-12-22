package dev.localllm.harness.infrastructure.out.routing;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.ChatCompletion;
import dev.localllm.harness.application.model.ChatRequest;
import dev.localllm.harness.application.port.out.ChatModelPort;
import dev.localllm.harness.application.port.out.LlmProviderAdapters;

/**
 * Streams from the provider named in the request; cancellation goes to the providers of all
 * running streams, even if they have been replaced in the meantime.
 */
@Component
public class RoutingChatModelAdapter implements ChatModelPort {

  private final LlmProviderRegistry registry;
  /** Provider of every running stream; listed once per stream. */
  private final List<LlmProviderAdapters> streaming = new CopyOnWriteArrayList<>();

  /**
   * Creates the adapter.
   *
   * @param registry provider adapters
   */
  public RoutingChatModelAdapter(LlmProviderRegistry registry) {
    this.registry = registry;
  }

  @Override
  public ChatCompletion stream(ChatRequest request, Consumer<ChatChunk> chunkConsumer) {
    return registry.withAvailable(request.provider(), provider -> {
      streaming.add(provider);
      try {
        return provider.stream(request, chunkConsumer);
      } finally {
        streaming.remove(provider);
      }
    });
  }

  @Override
  public void cancelActive() {
    Set.copyOf(streaming).forEach(LlmProviderAdapters::cancelActive);
  }
}
