package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.AddSessionToKnowledgeCommand;
import dev.localllm.harness.application.dto.command.CancelIndexingCommand;
import dev.localllm.harness.application.dto.command.CreateCollectionCommand;
import dev.localllm.harness.application.dto.command.DeleteCollectionCommand;
import dev.localllm.harness.application.dto.command.IndexCollectionCommand;
import dev.localllm.harness.application.dto.command.UpdateCollectionCommand;
import dev.localllm.harness.application.dto.query.ListCollectionsCriteria;
import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.dto.result.KnowledgeProgressResult;
import dev.localllm.harness.application.dto.result.KnowledgeSourceResult;
import dev.localllm.harness.application.exception.CollectionNotFoundException;
import dev.localllm.harness.application.exception.IndexingInProgressException;
import dev.localllm.harness.application.exception.KnowledgeRequiresProjectException;
import dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.application.fixture.FakeDocumentSourcePort;
import dev.localllm.harness.application.fixture.FakeEmbeddingPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySessionTranscriptPort;
import dev.localllm.harness.application.fixture.InMemoryVectorIndexPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSourceKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.TranscriptEntry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgeServicesTest {

  private static final Path APP = Path.of("/work/app");
  private static final Path DOCS = APP.resolve("docs");
  private static final Path NOTES = Path.of("/work/notes.md");

  private final InMemoryKnowledgeCatalogPort catalogPort = new InMemoryKnowledgeCatalogPort();
  private final KnowledgeCatalog catalog =
      new KnowledgeCatalog(catalogPort, new FakeProjectDirectoryPort());
  private final InMemoryVectorIndexPort index = new InMemoryVectorIndexPort();
  private final FakeDocumentSourcePort sources = new FakeDocumentSourcePort();
  private final FakeEmbeddingPort embedding = new FakeEmbeddingPort();
  private final TurnCancellation turns = new TurnCancellation();
  private final RecordingTurnOutputPort output = new RecordingTurnOutputPort();
  private final KnowledgeApplicationMapper mapper =
      Mappers.getMapper(KnowledgeApplicationMapper.class);
  private final KnowledgeIndexer indexer = new KnowledgeIndexer(catalogPort, index, sources,
      embedding, new TextChunker(), turns, output, mapper);
  private final InMemoryConversationPort conversation = new InMemoryConversationPort();
  private final InMemorySessionTranscriptPort transcripts =
      new InMemorySessionTranscriptPort(conversation);

  private final CreateCollectionService create =
      new CreateCollectionService(catalog, catalogPort, sources, embedding, mapper);
  private final UpdateCollectionService update =
      new UpdateCollectionService(catalog, catalogPort, sources, index, indexer, mapper);
  private final DeleteCollectionService delete =
      new DeleteCollectionService(catalog, catalogPort, index, indexer, mapper);
  private final IndexCollectionService indexing = new IndexCollectionService(catalog, indexer);
  private final CancelIndexingService cancel = new CancelIndexingService(catalog, indexer);
  private final ListCollectionsQueryService list =
      new ListCollectionsQueryService(catalog, index, indexer, mapper);
  private final AddSessionToKnowledgeService addSession =
      new AddSessionToKnowledgeService(catalogPort, transcripts, embedding, indexer);

  @Test
  void create_ProjectCollection_FixesActiveModelAndResolvesRelativeSources() {
    // Arrange
    sources.put(DOCS, "a.md", "# A");
    sources.putFile(NOTES.toString(), "notes");

    // Act
    KnowledgeCollectionResult result = create.execute(new CreateCollectionCommand(" docs ",
        KnowledgeScope.PROJECT, APP, List.of(Path.of("docs"), NOTES, Path.of("docs/"))));

    // Assert
    assertThat(result.name()).isEqualTo("docs");
    assertThat(result.project()).isEqualTo(APP.toString());
    assertThat(result.sources()).containsExactly(
        new KnowledgeSourceResult(KnowledgeSourceKind.FOLDER, DOCS.toString()),
        new KnowledgeSourceResult(KnowledgeSourceKind.FILE, NOTES.toString()));
    assertThat(result.embeddingModel()).isEqualTo(FakeEmbeddingPort.PROFILE.model());
    assertThat(catalogPort.findAll()).singleElement()
        .satisfies(collection -> assertThat(collection.embedding())
            .isEqualTo(FakeEmbeddingPort.PROFILE));
  }

  @Test
  void create_ProjectCollectionInChat_ThrowsKnowledgeRequiresProject() {
    // Arrange
    CreateCollectionCommand command = new CreateCollectionCommand("docs", KnowledgeScope.PROJECT,
        FakeInstructionsPort.CHATS, List.of());

    // Act & Assert
    assertThatThrownBy(() -> create.execute(command))
        .isInstanceOf(KnowledgeRequiresProjectException.class);
  }

  @Test
  void create_MissingSource_ThrowsKnowledgeSourceNotFound() {
    // Arrange
    CreateCollectionCommand command = new CreateCollectionCommand("docs", KnowledgeScope.GLOBAL,
        APP, List.of(Path.of("missing")));

    // Act & Assert
    assertThatThrownBy(() -> create.execute(command))
        .isInstanceOf(KnowledgeSourceNotFoundException.class)
        .hasMessageContaining("/work/app/missing");
    assertThat(catalogPort.findAll()).isEmpty();
  }

  @Test
  void index_ChangedNewAndRemovedFiles_EmbedsOnlyWhatChanged() {
    // Arrange
    createDocs();
    sources.put(DOCS, "kept.md", "kept");
    sources.put(DOCS, "changed.md", "before");
    sources.put(DOCS, "removed.md", "removed");
    indexing.execute(new IndexCollectionCommand("docs", APP));
    sources.put(DOCS, "changed.md", "after");
    sources.put(DOCS, "new.md", "new");
    sources.delete(DOCS, "removed.md");
    int embeddedBefore = embedding.embedded().size();

    // Act
    IndexingResult result = indexing.execute(new IndexCollectionCommand("docs", APP));

    // Assert
    assertThat(result).isEqualTo(new IndexingResult("docs", 2, 1, 1, 2, false));
    assertThat(embedding.embedded().subList(embeddedBefore, embedding.embedded().size()))
        .containsExactly("after", "new");
    KnowledgeCollection docs = catalogPort.findAll().getFirst();
    assertThat(index.documents(docs.id())).containsOnlyKeys(
        DOCS.resolve("kept.md").toString(), DOCS.resolve("changed.md").toString(),
        DOCS.resolve("new.md").toString());
    assertThat(index.chunks(docs.id(), DOCS.resolve("new.md").toString()).getFirst().source())
        .isEqualTo(DOCS.resolve("new.md").toString());
    assertThat(output.knowledgeProgress()).last()
        .isEqualTo(new KnowledgeProgressResult(docs.id().toString(), "docs", 2, 2));
  }

  @Test
  void index_ActiveModelChanged_ReindexesEverythingWithTheNewModel() {
    // Arrange
    createDocs();
    sources.put(DOCS, "a.md", "alpha");
    indexing.execute(new IndexCollectionCommand("docs", APP));
    EmbeddingProfile bge = new EmbeddingProfile("ollama", "bge-m3", 4, "", "");
    embedding.use(bge);

    // Act
    IndexingResult result = indexing.execute(new IndexCollectionCommand("docs", APP));

    // Assert
    assertThat(result.indexed()).isEqualTo(1);
    assertThat(catalogPort.findAll().getFirst().embedding()).isEqualTo(bge);
  }

  @Test
  void index_CancelledDuringTheFirstDocument_StopsBeforeTheNext() {
    // Arrange
    createDocs();
    sources.put(DOCS, "a.md", "alpha");
    sources.put(DOCS, "b.md", "beta");
    embedding.onEmbed(() -> cancel.execute(new CancelIndexingCommand("docs", APP)));

    // Act
    IndexingResult result = indexing.execute(new IndexCollectionCommand("docs", APP));

    // Assert
    assertThat(result.indexed()).isEqualTo(1);
    assertThat(result.cancelled()).isTrue();
    assertThat(cancel.execute(new CancelIndexingCommand("docs", APP))).isFalse();
  }

  @Test
  void index_SameCollectionWhileIndexing_ThrowsIndexingInProgress() {
    // Arrange
    createDocs();
    sources.put(DOCS, "a.md", "alpha");
    embedding.onEmbed(() -> assertThatThrownBy(
        () -> indexing.execute(new IndexCollectionCommand("docs", APP)))
        .isInstanceOf(IndexingInProgressException.class));

    // Act
    IndexingResult result = indexing.execute(new IndexCollectionCommand("docs", APP));

    // Assert
    assertThat(result.indexed()).isEqualTo(1);
    assertThat(embedding.embedded()).containsExactly("alpha");
  }

  @Test
  void index_WhileATurnRuns_WaitsForItsEnd() throws Exception {
    // Arrange
    createDocs();
    sources.put(DOCS, "a.md", "alpha");
    turns.start();

    // Act
    CompletableFuture<IndexingResult> running = CompletableFuture.supplyAsync(
        () -> indexing.execute(new IndexCollectionCommand("docs", APP)));
    Thread.sleep(400);
    List<String> embeddedDuringTurn = embedding.embedded();
    turns.finish();
    IndexingResult result = running.get(5, TimeUnit.SECONDS);

    // Assert
    assertThat(embeddedDuringTurn).isEmpty();
    assertThat(result.indexed()).isEqualTo(1);
  }

  @Test
  void update_RemoveSourceAndSwitchOff_DropsItsDocumentsAtOnce() {
    // Arrange
    createDocs();
    sources.put(DOCS, "a.md", "alpha");
    sources.putFile(NOTES.toString(), "notes");
    update.execute(new UpdateCollectionCommand("docs", APP, List.of(NOTES), List.of(), null));
    indexing.execute(new IndexCollectionCommand("docs", APP));

    // Act
    KnowledgeCollectionResult result = update.execute(new UpdateCollectionCommand("docs", APP,
        List.of(), List.of(DOCS.toString()), false));

    // Assert
    assertThat(result.sources()).containsExactly(
        new KnowledgeSourceResult(KnowledgeSourceKind.FILE, NOTES.toString()));
    assertThat(result.enabled()).isFalse();
    assertThat(result.documents()).isEqualTo(1);
    assertThat(index.documents(catalogPort.findAll().getFirst().id()))
        .containsOnlyKeys(NOTES.toString());
  }

  @Test
  void delete_IndexedCollection_RemovesManifestAndIndex() {
    // Arrange
    createDocs();
    sources.put(DOCS, "a.md", "alpha");
    indexing.execute(new IndexCollectionCommand("docs", APP));
    KnowledgeCollection docs = catalogPort.findAll().getFirst();

    // Act
    KnowledgeCollectionResult result = delete.execute(new DeleteCollectionCommand("docs", APP));

    // Assert
    assertThat(result.name()).isEqualTo("docs");
    assertThat(catalogPort.findAll()).isEmpty();
    assertThat(index.documents(docs.id())).isEmpty();
    assertThatThrownBy(() -> indexing.execute(new IndexCollectionCommand("docs", APP)))
        .isInstanceOf(CollectionNotFoundException.class);
  }

  @Test
  void list_ProjectSession_CountsIndexedDocuments() {
    // Arrange
    createDocs();
    sources.put(DOCS, "a.md", "alpha");
    sources.put(DOCS, "b.md", "beta");
    indexing.execute(new IndexCollectionCommand("docs", APP));

    // Act
    List<KnowledgeCollectionResult> collections =
        list.execute(new ListCollectionsCriteria(APP));

    // Assert
    assertThat(collections).singleElement().satisfies(collection -> {
      assertThat(collection.documents()).isEqualTo(2);
      assertThat(collection.indexing()).isFalse();
    });
    assertThat(list.execute(new ListCollectionsCriteria(FakeInstructionsPort.CHATS))).isEmpty();
  }

  @Test
  void addSession_TwiceTheSameSession_CreatesConversationsAndEmbedsItOnce() {
    // Arrange
    SessionId sessionId = SessionId.newId();
    transcripts.add(sessionId,
        new TranscriptEntry.Message(new ChatMessage(Role.USER, "What is RAG?")));
    sources.putFile(sessionId.toString(), "Question:\nWhat is RAG?");

    // Act
    IndexingResult first = addSession.execute(new AddSessionToKnowledgeCommand(sessionId));
    IndexingResult second = addSession.execute(new AddSessionToKnowledgeCommand(sessionId));

    // Assert
    assertThat(first.collection()).isEqualTo(AddSessionToKnowledgeService.CONVERSATIONS);
    assertThat(first.indexed()).isEqualTo(1);
    assertThat(second.unchanged()).isEqualTo(1);
    assertThat(catalogPort.findAll()).singleElement().satisfies(collection -> {
      assertThat(collection.scope()).isEqualTo(KnowledgeScope.GLOBAL);
      assertThat(collection.sources()).hasSize(1);
    });
    assertThat(index.documents(catalogPort.findAll().getFirst().id()))
        .isEqualTo(Map.of(sessionId.toString(), "Question:\nWhat is RAG?"));
  }

  @Test
  void addSession_WithoutMessages_ThrowsSessionNotFound() {
    // Arrange
    AddSessionToKnowledgeCommand command = new AddSessionToKnowledgeCommand(SessionId.newId());

    // Act & Assert
    assertThatThrownBy(() -> addSession.execute(command))
        .isInstanceOf(SessionNotFoundException.class);
    assertThat(catalogPort.findAll()).isEmpty();
  }

  private void createDocs() {
    sources.put(DOCS, ".keep", "");
    create.execute(new CreateCollectionCommand("docs", KnowledgeScope.PROJECT, APP,
        List.of(Path.of("docs"))));
    sources.delete(DOCS, ".keep");
  }
}
