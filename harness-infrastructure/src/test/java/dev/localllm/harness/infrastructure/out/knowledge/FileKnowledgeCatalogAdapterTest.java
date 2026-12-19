package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.ChunkingPolicy;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.knowledge.mapper.KnowledgeFileMapper;

import static org.assertj.core.api.Assertions.assertThat;

class FileKnowledgeCatalogAdapterTest {

  private static final EmbeddingProfile NOMIC = new EmbeddingProfile("ollama",
      "nomic-embed-text", 768, "search_document: ", "search_query: ");

  @TempDir
  private Path home;

  @Test
  void findAll_SavedCollections_RestoresThemInCreationOrder() {
    // Arrange
    FileKnowledgeCatalogAdapter catalog = adapter();
    KnowledgeCollection project = new KnowledgeCollection(KnowledgeCollectionId.newId(), "docs",
        KnowledgeScope.PROJECT, Path.of("/work/app"),
        List.of(KnowledgeSource.folder(Path.of("/work/app/docs")),
            KnowledgeSource.session(SessionId.newId())),
        NOMIC, new ChunkingPolicy(1000, 100), false);
    KnowledgeCollection global = new KnowledgeCollection(KnowledgeCollectionId.newId(), "notes",
        KnowledgeScope.GLOBAL, null, List.of(), NOMIC, ChunkingPolicy.DEFAULT, true);
    catalog.save(project);
    catalog.save(global);

    // Act
    List<KnowledgeCollection> collections = adapter().findAll();

    // Assert
    assertThat(collections).containsExactly(project, global);
  }

  @Test
  void findAll_DeletedAndCorruptedManifests_AreSkipped() throws IOException {
    // Arrange
    FileKnowledgeCatalogAdapter catalog = adapter();
    KnowledgeCollection kept = collection("kept");
    KnowledgeCollection deleted = collection("deleted");
    catalog.save(kept);
    catalog.save(deleted);
    catalog.delete(deleted.id());
    Path broken = home.resolve("knowledge").resolve(KnowledgeCollectionId.newId().toString());
    Files.createDirectories(broken);
    Files.writeString(broken.resolve("manifest.json"), "{not json");

    // Act
    List<KnowledgeCollection> collections = catalog.findAll();

    // Assert
    assertThat(collections).containsExactly(kept);
  }

  @Test
  void findAll_NoDirectory_IsEmpty() {
    // Act & Assert
    assertThat(adapter().findAll()).isEmpty();
  }

  private static KnowledgeCollection collection(String name) {
    return new KnowledgeCollection(KnowledgeCollectionId.newId(), name, KnowledgeScope.GLOBAL,
        null, List.of(), NOMIC, ChunkingPolicy.DEFAULT, true);
  }

  private FileKnowledgeCatalogAdapter adapter() {
    return new FileKnowledgeCatalogAdapter(TestProperties.create(home, false),
        JsonMapper.builder().build(), Mappers.getMapper(KnowledgeFileMapper.class));
  }
}
