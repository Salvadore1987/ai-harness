package dev.localllm.harness.infrastructure.out.memory;

import java.util.Optional;

import org.springframework.stereotype.Component;

import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.port.out.SessionSettingsPort;

/**
 * Switches of a session as {@code settings} lines of its JSONL file; the last line wins.
 */
@Component
public class JsonlSessionSettingsAdapter implements SessionSettingsPort {

  private final JsonlChatMemoryRepository repository;

  /**
   * Creates the adapter.
   *
   * @param repository session files
   */
  public JsonlSessionSettingsAdapter(JsonlChatMemoryRepository repository) {
    this.repository = repository;
  }

  @Override
  public Optional<Boolean> memoryEnabled(SessionId sessionId) {
    return repository.latestMemoryEnabled(sessionId.toString());
  }

  @Override
  public void saveMemoryEnabled(SessionId sessionId, boolean enabled) {
    repository.appendSettings(sessionId.toString(), enabled);
  }
}
