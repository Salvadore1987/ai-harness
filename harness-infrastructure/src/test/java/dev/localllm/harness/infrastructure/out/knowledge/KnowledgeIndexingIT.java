package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.dto.command.CreateCollectionCommand;
import dev.localllm.harness.application.dto.command.IndexCollectionCommand;
import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.fixture.FakeEmbeddingPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.InMemoryConversationPort;
import dev.localllm.harness.application.fixture.InMemorySessionTranscriptPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.service.CreateCollectionService;
import dev.localllm.harness.application.service.IndexCollectionService;
import dev.localllm.harness.application.service.KnowledgeCatalog;
import dev.localllm.harness.application.service.KnowledgeIndexer;
import dev.localllm.harness.application.service.TextChunker;
import dev.localllm.harness.application.service.TurnCancellation;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.knowledge.mapper.KnowledgeFileMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Indexes a temporary folder with the file adapters and a fake embedding model.
 */
class KnowledgeIndexingIT {

  @TempDir
  private Path home;
  @TempDir
  private Path docs;

  @Test
  void index_ChangedNewAndDeletedFiles_KeepsTheIndexInLineWithTheFolder() throws IOException {
    // Arrange
    HarnessProperties properties = TestProperties.create(home, false);
    KnowledgeFileMapper fileMapper = Mappers.getMapper(KnowledgeFileMapper.class);
    FileKnowledgeCatalogAdapter catalogPort =
        new FileKnowledgeCatalogAdapter(properties, JsonMapper.builder().build(), fileMapper);
    FileVectorIndexAdapter index =
        new FileVectorIndexAdapter(properties, JsonMapper.builder().build(), fileMapper);
    FileDocumentSourceAdapter sources = new FileDocumentSourceAdapter(properties,
        new InMemorySessionTranscriptPort(new InMemoryConversationPort()));
    FakeEmbeddingPort embedding = new FakeEmbeddingPort();
    KnowledgeApplicationMapper mapper = Mappers.getMapper(KnowledgeApplicationMapper.class);
    KnowledgeCatalog catalog = new KnowledgeCatalog(catalogPort, new FakeProjectDirectoryPort());
    KnowledgeIndexer indexer = new KnowledgeIndexer(catalogPort, index, sources, embedding,
        new TextChunker(), new TurnCancellation(), new RecordingTurnOutputPort(), mapper);
    IndexCollectionService indexing = new IndexCollectionService(catalog, indexer);
    new CreateCollectionService(catalog, catalogPort, sources, embedding, mapper).execute(
        new CreateCollectionCommand("docs", KnowledgeScope.GLOBAL, docs, List.of(Path.of("."))));
    Files.writeString(docs.resolve("a.md"), "# A\nbefore");
    Files.writeString(docs.resolve("b.md"), "# B\ngone soon");
    Files.writeString(docs.resolve("c.md"), "# C\nignored");
    Files.writeString(docs.resolve(".gitignore"), "c.md\n");
    Files.writeString(docs.resolve(".env"), "TOKEN=secret");
    IndexingResult first = indexing.execute(new IndexCollectionCommand("docs", docs));
    Files.writeString(docs.resolve("a.md"), "# A\nafter");
    Files.writeString(docs.resolve("d.md"), "# D\nnew");
    Files.delete(docs.resolve("b.md"));

    // Act
    IndexingResult second = indexing.execute(new IndexCollectionCommand("docs", docs));

    // Assert
    assertThat(first).isEqualTo(new IndexingResult("docs", 2, 0, 0, 2, false));
    assertThat(second).isEqualTo(new IndexingResult("docs", 2, 1, 0, 2, false));
    assertThat(index.documents(catalogPort.findAll().getFirst().id())).containsOnlyKeys(
        docs.resolve("a.md").toString(), docs.resolve("d.md").toString());
    assertThat(embedding.embedded()).noneMatch(text -> text.contains("ignored")
        || text.contains("TOKEN"));
  }
}
