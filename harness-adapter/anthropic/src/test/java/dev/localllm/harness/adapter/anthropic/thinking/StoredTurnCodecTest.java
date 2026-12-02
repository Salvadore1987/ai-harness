package dev.localllm.harness.adapter.anthropic.thinking;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.adapter.anthropic.dto.StoredBlock;
import dev.localllm.harness.adapter.anthropic.dto.StoredTurn;
import dev.localllm.harness.application.model.LlmProvider;
import dev.localllm.harness.application.model.ProviderState;

import static org.assertj.core.api.Assertions.assertThat;

class StoredTurnCodecTest {

  private final StoredTurnCodec codec = new StoredTurnCodec();

  @Test
  void decode_OfEncodedTurn_ReturnsTheSameTurn() {
    // Arrange
    StoredTurn turn = new StoredTurn(StoredTurnCodec.VERSION, "abc", List.of(
        new StoredBlock(StoredBlock.THINKING, "Hmm", "c2ln", null, null, null, null)));

    // Act
    Optional<StoredTurn> decoded = codec.decode(codec.encode(turn));

    // Assert
    assertThat(decoded).contains(turn);
  }

  @Test
  void decode_StateOfAnotherProviderOrUnreadable_ReturnsEmpty() {
    // Act
    Optional<StoredTurn> foreign = codec.decode(new ProviderState(LlmProvider.OLLAMA, "{}"));
    Optional<StoredTurn> broken = codec.decode(new ProviderState(LlmProvider.ANTHROPIC, "{"));
    Optional<StoredTurn> newer = codec.decode(new ProviderState(LlmProvider.ANTHROPIC,
        "{\"version\":99,\"prefix\":\"a\",\"blocks\":[]}"));

    // Assert
    assertThat(foreign).isEmpty();
    assertThat(broken).isEmpty();
    assertThat(newer).isEmpty();
  }
}
