package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.ToggleKnowledgeCommand;
import dev.localllm.harness.application.dto.query.SearchKnowledgeCriteria;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.exception.CollectionNotFoundException;
import dev.localllm.harness.application.exception.EmbeddingModelMismatchException;
import dev.localllm.harness.application.fixture.FakeEmbeddingPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.fixture.InMemoryVectorIndexPort;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.SessionId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SearchKnowledgeServiceTest {

  private static final Path CWD = Path.of("/work/app");

  private final InMemoryKnowledgeCatalogPort collections = new InMemoryKnowledgeCatalogPort();
  private final InMemoryVectorIndexPort index = new InMemoryVectorIndexPort();
  private final FakeEmbeddingPort embedding = new FakeEmbeddingPort();
  private final KnowledgeApplicationMapper mapper =
      Mappers.getMapper(KnowledgeApplicationMapper.class);
  private final SearchKnowledgeQueryService search =
      new SearchKnowledgeQueryService(collections.catalog(), index, embedding, mapper);

  @Test
  void search_SeveralCollections_MergesTheClosestHitsOfTheEnabledOnes() {
    // Arrange
    KnowledgeCollectionId docs = collections.global("docs", true);
    KnowledgeCollectionId notes = collections.global("notes", true);
    KnowledgeCollectionId off = collections.global("off", false);
    index.found(docs, "a", 0.9);
    index.found(docs, "b", 0.3);
    index.found(notes, "c", 0.6);
    index.found(off, "d", 1.0);

    // Act
    List<KnowledgeHitResult> hits =
        search.execute(new SearchKnowledgeCriteria(CWD, "question", null, 2));

    // Assert
    assertThat(hits).containsExactly(
        new KnowledgeHitResult("docs", "/docs/a.md", 1, 3, null, 0.9, "a"),
        new KnowledgeHitResult("notes", "/docs/c.md", 1, 3, null, 0.6, "c"));
  }

  @Test
  void search_NamedCollection_SearchesOnlyIt() {
    // Arrange
    index.found(collections.global("docs", true), "a", 0.9);
    index.found(collections.global("notes", true), "c", 0.6);

    // Act
    List<KnowledgeHitResult> hits =
        search.execute(new SearchKnowledgeCriteria(CWD, "question", "notes", null));

    // Assert
    assertThat(hits).extracting(KnowledgeHitResult::text).containsExactly("c");
  }

  @Test
  void search_NamedCollectionSwitchedOff_ThrowsCollectionNotFound() {
    // Arrange
    collections.global("docs", false);

    // Act & Assert
    assertThatThrownBy(() ->
        search.execute(new SearchKnowledgeCriteria(CWD, "question", "docs", null)))
        .isInstanceOf(CollectionNotFoundException.class);
  }

  @Test
  void search_AnotherActiveModel_ThrowsEmbeddingModelMismatch() {
    // Arrange
    collections.global("docs", true);
    embedding.use(new EmbeddingProfile("ollama", "bge-m3", 4, "", ""));

    // Act & Assert
    assertThatThrownBy(() ->
        search.execute(new SearchKnowledgeCriteria(CWD, "question", null, null)))
        .isInstanceOf(EmbeddingModelMismatchException.class)
        .hasMessageContaining("bge-m3");
  }

  @Test
  void toggle_SessionWithoutStoredTurn_StoresNothing() {
    // Arrange
    SessionId sessionId = SessionId.newId();
    InMemorySessionSettingsPort settings = new InMemorySessionSettingsPort();
    ToggleKnowledgeService toggle =
        new ToggleKnowledgeService(new FakeSessionCatalogPort(), settings, mapper);

    // Act
    boolean enabled = toggle.execute(new ToggleKnowledgeCommand(sessionId, false)).enabled();

    // Assert
    assertThat(enabled).isFalse();
    assertThat(settings.knowledgeEnabled(sessionId)).isEmpty();
  }
}
