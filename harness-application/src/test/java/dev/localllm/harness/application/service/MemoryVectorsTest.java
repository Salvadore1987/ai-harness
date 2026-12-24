package dev.localllm.harness.application.service;

import java.time.Instant;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.EmbeddingModelNotFoundException;
import dev.localllm.harness.application.fixture.FakeEmbeddingPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemoryVectorIndexPort;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;

import static org.assertj.core.api.Assertions.assertThat;

class MemoryVectorsTest {

  private static final Instant NOW = Instant.parse("2026-12-20T10:00:00Z");

  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final InMemoryVectorIndexPort index = new InMemoryVectorIndexPort();
  private final FakeEmbeddingPort embeddings = new FakeEmbeddingPort();
  private final MemoryVectors vectors = new MemoryVectors(memory, index, embeddings);

  @Test
  void closest_SeveralEntries_OrdersThemBySimilarity() {
    // Arrange
    MemoryEntry far = remember("порт");
    MemoryEntry close = remember("релиз");
    embeddings.place("релиз", 0, 1, 0, 0);
    embeddings.place("когда релиз?", 0, 1, 0, 0);

    // Act & Assert
    assertThat(vectors.closest("когда релиз?")).containsExactly(close.id(), far.id());
  }

  @Test
  void refresh_ChangedAndForgottenEntries_EmbedsOnlyTheChangedOneWithoutItsText() {
    // Arrange
    MemoryEntry kept = remember("kept");
    MemoryEntry changed = remember("old");
    MemoryEntry forgotten = remember("forgotten");
    vectors.refresh();
    memory.save(changed.withText("new", NOW.plusSeconds(1)));
    memory.delete(forgotten.id());

    // Act
    vectors.refresh();

    // Assert
    assertThat(embeddings.embedded()).containsExactly("kept", "old", "forgotten", "new");
    assertThat(index.documents(MemoryVectors.INDEX)).containsOnlyKeys(
        kept.id().toString(), changed.id().toString());
    assertThat(index.chunks(MemoryVectors.INDEX, kept.id().toString()))
        .extracting(KnowledgeChunk::text).containsExactly("");
  }

  @Test
  void refresh_OtherEmbeddingModel_EmbedsEveryEntryAgain() {
    // Arrange
    remember("fact");
    vectors.refresh();
    embeddings.use(new EmbeddingProfile("ollama", "bge-m3", 4, "", ""));

    // Act
    vectors.refresh();

    // Assert
    assertThat(embeddings.embedded()).containsExactly("fact", "fact");
  }

  @Test
  void closest_AfterAFailure_IsEmptyAndThenEmbedsWhatWasMissed() {
    // Arrange
    MemoryEntry entry = remember("fact");
    embeddings.onEmbed(() -> {
      throw new EmbeddingModelNotFoundException("qwen3-embedding:0.6b");
    });
    vectors.refresh();

    // Act & Assert
    assertThat(vectors.closest("question")).isEmpty();
    embeddings.onEmbed(() -> { });
    assertThat(vectors.closest("question")).containsExactly(entry.id());
  }

  private MemoryEntry remember(String text) {
    MemoryEntry entry =
        new MemoryEntry(MemoryId.newId(), MemoryScope.GLOBAL, null, text, NOW, NOW, null);
    memory.save(entry);
    return entry;
  }
}
