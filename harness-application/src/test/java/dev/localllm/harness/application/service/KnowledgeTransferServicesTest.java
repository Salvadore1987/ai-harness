package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.CreateCollectionCommand;
import dev.localllm.harness.application.dto.command.ExportCollectionCommand;
import dev.localllm.harness.application.dto.command.ImportCollectionCommand;
import dev.localllm.harness.application.dto.command.IndexCollectionCommand;
import dev.localllm.harness.application.dto.result.ExportedCollectionResult;
import dev.localllm.harness.application.dto.result.ImportedCollectionResult;
import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.exception.IndexingInProgressException;
import dev.localllm.harness.application.exception.KnowledgeRequiresProjectException;
import dev.localllm.harness.application.fixture.FakeDocumentSourcePort;
import dev.localllm.harness.application.fixture.FakeEmbeddingPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.InMemoryAnswerFilePort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeBundlePort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryVectorIndexPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.KnowledgeBundle;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeExportFormat;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.KnowledgeSourceKind;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgeTransferServicesTest {

  private static final Path APP = Path.of("/work/app");
  private static final Path DOCS = APP.resolve("docs");
  private static final Path OTHER_DOCS = Path.of("/work/me/docs");
  private static final Path NOTES = Path.of("/work/me/notes.md");
  private static final Path BUNDLE = APP.resolve("docs.harness-kb.zip");
  private static final EmbeddingProfile BGE =
      new EmbeddingProfile("ollama", "bge-m3", 3, "", "");

  private final InMemoryKnowledgeCatalogPort catalogPort = new InMemoryKnowledgeCatalogPort();
  private final KnowledgeCatalog catalog = catalogPort.catalog();
  private final InMemoryVectorIndexPort index = new InMemoryVectorIndexPort();
  private final FakeDocumentSourcePort sources = new FakeDocumentSourcePort();
  private final FakeEmbeddingPort embedding = new FakeEmbeddingPort();
  private final InMemoryKnowledgeBundlePort bundles = new InMemoryKnowledgeBundlePort();
  private final KnowledgeApplicationMapper mapper =
      Mappers.getMapper(KnowledgeApplicationMapper.class);
  private final KnowledgeIndexer indexer = new KnowledgeIndexer(catalogPort, index, sources,
      embedding, new TextChunker(), new TurnCancellation(), new RecordingTurnOutputPort(), mapper);
  private final IndexCollectionService indexing = new IndexCollectionService(catalog, indexer);
  private final ExportCollectionService export = new ExportCollectionService(catalog, index,
      indexer, bundles, new InMemoryAnswerFilePort().withDirectory(APP),
      Clock.fixed(Instant.EPOCH, ZoneOffset.UTC), mapper);
  private final ImportCollectionService importing = new ImportCollectionService(catalog,
      catalogPort, index, embedding, bundles, indexer, mapper);

  @BeforeEach
  void indexDocs() {
    sources.put(DOCS, "guide/a.md", "alpha");
    sources.put(OTHER_DOCS, "b.md", "beta");
    sources.putFile(NOTES.toString(), "notes");
    new CreateCollectionService(catalog, catalogPort, sources, embedding, mapper).execute(
        new CreateCollectionCommand("docs", KnowledgeScope.PROJECT, APP,
            List.of(DOCS, OTHER_DOCS, NOTES)));
    indexing.execute(new IndexCollectionCommand("docs", APP));
  }

  @Test
  void export_SeveralSources_ReplacesAbsolutePathsWithUniqueSourceNames() {
    // Act
    ExportedCollectionResult result = export.execute(exportCommand(true));

    // Assert
    assertThat(result).isEqualTo(new ExportedCollectionResult("docs", BUNDLE, 3, true));
    KnowledgeBundle bundle = bundles.read(BUNDLE);
    assertThat(bundle.sources()).containsExactly(
        new KnowledgeSource(KnowledgeSourceKind.FOLDER, "docs"),
        new KnowledgeSource(KnowledgeSourceKind.FOLDER, "2-docs"),
        new KnowledgeSource(KnowledgeSourceKind.FILE, "notes.md"));
    assertThat(bundle.chunks()).extracting(chunk -> chunk.chunk().source())
        .containsExactly("docs/guide/a.md", "2-docs/b.md", "notes.md");
    assertThat(bundle.hasVectors()).isTrue();
  }

  @Test
  void export_DuringIndexing_ThrowsIndexingInProgress() {
    // Arrange
    sources.put(DOCS, "new.md", "new");
    embedding.onEmbed(() -> assertThatThrownBy(() -> export.execute(exportCommand(true)))
        .isInstanceOf(IndexingInProgressException.class));

    // Act
    IndexingResult result = indexing.execute(new IndexCollectionCommand("docs", APP));

    // Assert
    assertThat(result.indexed()).isEqualTo(1);
    assertThatThrownBy(() -> bundles.read(BUNDLE)).isNotNull();
  }

  @Test
  void import_SameModelAndTakenName_KeepsVectorsUnderANumberedName() {
    // Arrange
    export.execute(exportCommand(true));
    int embeddedBefore = embedding.embedded().size();

    // Act
    ImportedCollectionResult result = importing.execute(importCommand(APP));

    // Assert
    assertThat(result).isEqualTo(new ImportedCollectionResult("docs-2", 3, 3, false));
    assertThat(embedding.embedded()).hasSize(embeddedBefore);
    KnowledgeCollection imported = catalogPort.findAll().getLast();
    assertThat(imported.project()).isEqualTo(APP);
    assertThat(imported.sources()).extracting(KnowledgeSource::kind)
        .containsOnly(KnowledgeSourceKind.IMPORTED);
    assertThat(index.documents(imported.id()))
        .containsOnlyKeys("docs/guide/a.md", "2-docs/b.md", "notes.md");
  }

  @Test
  void import_AnotherModel_EmbedsTheTextAgain() {
    // Arrange
    export.execute(exportCommand(true));
    embedding.use(BGE);

    // Act
    ImportedCollectionResult result = importing.execute(importCommand(APP));

    // Assert
    assertThat(result.reembedded()).isTrue();
    KnowledgeCollection imported = catalogPort.findAll().getLast();
    assertThat(imported.embedding()).isEqualTo(BGE);
    assertThat(index.chunks(imported.id(), 3)).hasSize(3)
        .allSatisfy(chunk -> assertThat(chunk.vector()).hasSize(3));
  }

  @Test
  void import_WithoutVectors_EmbedsTheText() {
    // Arrange
    export.execute(exportCommand(false));

    // Act
    ImportedCollectionResult result = importing.execute(importCommand(APP));

    // Assert
    assertThat(bundles.read(BUNDLE).hasVectors()).isFalse();
    assertThat(result.reembedded()).isTrue();
  }

  @Test
  void import_ProjectBundleInChat_ThrowsKnowledgeRequiresProject() {
    // Arrange
    export.execute(exportCommand(true));

    // Act & Assert
    assertThatThrownBy(() -> importing.execute(importCommand(FakeInstructionsPort.CHATS)))
        .isInstanceOf(KnowledgeRequiresProjectException.class);
    assertThat(catalogPort.findAll()).hasSize(1);
  }

  @Test
  void index_ImportedCollection_KeepsItsDocumentsAndFollowsTheModel() {
    // Arrange
    export.execute(exportCommand(true));
    importing.execute(importCommand(APP));
    KnowledgeCollection imported = catalogPort.findAll().getLast();

    // Act
    IndexingResult sameModel = indexing.execute(new IndexCollectionCommand("docs-2", APP));
    embedding.use(BGE);
    IndexingResult otherModel = indexing.execute(new IndexCollectionCommand("docs-2", APP));

    // Assert
    assertThat(sameModel).isEqualTo(new IndexingResult("docs-2", 0, 0, 3, 0, false));
    assertThat(otherModel).isEqualTo(sameModel);
    assertThat(catalogPort.findAll().getLast().embedding()).isEqualTo(BGE);
    assertThat(index.chunks(imported.id(), 3))
        .extracting(chunk -> chunk.chunk().text()).containsExactly("alpha", "beta", "notes");
  }

  @Test
  void index_ImportedCollectionCancelledWhileTheModelChanges_LeavesItAsItWas() {
    // Arrange
    export.execute(exportCommand(true));
    importing.execute(importCommand(APP));
    KnowledgeCollection imported = catalogPort.findAll().getLast();
    embedding.use(BGE);
    embedding.onEmbed(() -> indexer.cancel(imported.id()));

    // Act
    IndexingResult result = indexing.execute(new IndexCollectionCommand("docs-2", APP));

    // Assert
    assertThat(result.cancelled()).isTrue();
    assertThat(catalogPort.findAll().getLast()).isEqualTo(imported);
    assertThat(index.documents(imported.id())).hasSize(3);
  }

  @Test
  void export_ImportedCollection_KeepsItsPaths() {
    // Arrange
    export.execute(exportCommand(true));
    importing.execute(importCommand(APP));

    // Act
    export.execute(new ExportCollectionCommand("docs-2", APP, "again.zip",
        KnowledgeExportFormat.BUNDLE, true));

    // Assert
    assertThat(bundles.read(APP.resolve("again.zip")).chunks())
        .extracting(chunk -> chunk.chunk().source())
        .containsExactly("docs/guide/a.md", "2-docs/b.md", "notes.md");
  }

  private static ExportCollectionCommand exportCommand(boolean vectors) {
    return new ExportCollectionCommand("docs", APP, "", KnowledgeExportFormat.BUNDLE, vectors);
  }

  private static ImportCollectionCommand importCommand(Path workingDirectory) {
    return new ImportCollectionCommand(workingDirectory, BUNDLE.toString());
  }
}
