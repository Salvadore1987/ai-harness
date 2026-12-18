package dev.localllm.harness.adapter.anthropic.thinking;

import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.adapter.anthropic.dto.StoredTurn;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.ProviderState;

/**
 * Writes a stored Claude answer as provider state and reads it back.
 *
 * <p>State of another provider, of another format version or that cannot be read is ignored:
 * the message is then sent without its thinking, which the API accepts.
 */
@Component
public class StoredTurnCodec {

  /** Current format version of {@link StoredTurn}. */
  public static final int VERSION = 1;

  private static final Logger log = LoggerFactory.getLogger(StoredTurnCodec.class);

  /**
   * Writes an answer as provider state.
   *
   * @param turn answer with its blocks and prefix digest
   * @return provider state of the Anthropic provider
   */
  public ProviderState encode(StoredTurn turn) {
    return new ProviderState(ProviderId.ANTHROPIC, JsonMapper.shared().writeValueAsString(turn));
  }

  /**
   * Reads an answer from provider state.
   *
   * @param state provider state of a message, {@code null} if it has none
   * @return the answer, or empty if the state is missing or not usable
   */
  public Optional<StoredTurn> decode(@Nullable ProviderState state) {
    if (state == null || !ProviderId.ANTHROPIC.equals(state.provider())) {
      return Optional.empty();
    }
    try {
      StoredTurn turn = JsonMapper.shared().readValue(state.data(), StoredTurn.class);
      return turn.version() == VERSION ? Optional.of(turn) : Optional.empty();
    } catch (JacksonException e) {
      log.warn("Ignoring unreadable Claude provider state: {}", e.getOriginalMessage());
      return Optional.empty();
    }
  }
}
