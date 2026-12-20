package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.exception.CollectionNotFoundException;
import dev.localllm.harness.application.exception.InvalidCollectionNameException;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.model.ChunkingPolicy;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KnowledgeCatalogTest {

  private static final Path APP = Path.of("/work/app");
  private static final Path OTHER = Path.of("/work/other");
  private static final EmbeddingProfile QWEN =
      new EmbeddingProfile("ollama", "qwen3-embedding:0.6b", 1024, "", "");

  private final InMemoryKnowledgeCatalogPort port = new InMemoryKnowledgeCatalogPort();
  private final KnowledgeCatalog catalog =
      new KnowledgeCatalog(port, new FakeProjectDirectoryPort());

  @Test
  void visible_ProjectSession_SeesGlobalThenOwnProject() {
    // Arrange
    KnowledgeCollection otherDocs = save("docs", KnowledgeScope.PROJECT, OTHER);
    KnowledgeCollection notes = save("notes", KnowledgeScope.GLOBAL, null);
    KnowledgeCollection appDocs = save("docs", KnowledgeScope.PROJECT, APP);

    // Act
    List<KnowledgeCollection> visible = catalog.visible(APP);

    // Assert
    assertThat(visible).containsExactly(notes, appDocs).doesNotContain(otherDocs);
  }

  @Test
  void visible_Chat_SeesOnlyGlobal() {
    // Arrange
    KnowledgeCollection notes = save("notes", KnowledgeScope.GLOBAL, null);
    save("docs", KnowledgeScope.PROJECT, APP);

    // Act
    List<KnowledgeCollection> visible = catalog.visible(FakeInstructionsPort.CHATS);

    // Assert
    assertThat(visible).containsExactly(notes);
  }

  @Test
  void visible_NoDirectory_ListsAllWithProjectsByPath() {
    // Arrange
    KnowledgeCollection other = save("docs", KnowledgeScope.PROJECT, OTHER);
    KnowledgeCollection app = save("docs", KnowledgeScope.PROJECT, APP);
    KnowledgeCollection notes = save("notes", KnowledgeScope.GLOBAL, null);

    // Act
    List<KnowledgeCollection> visible = catalog.visible(null);

    // Assert
    assertThat(visible).containsExactly(notes, app, other);
  }

  @Test
  void resolve_NameInBothScopes_PrefersProject() {
    // Arrange
    save("docs", KnowledgeScope.GLOBAL, null);
    KnowledgeCollection project = save("docs", KnowledgeScope.PROJECT, APP);

    // Act
    KnowledgeCollection resolved = catalog.resolve(" docs ", APP);

    // Assert
    assertThat(resolved).isEqualTo(project);
  }

  @Test
  void resolve_ById_FindsCollectionOfAnotherProject() {
    // Arrange
    KnowledgeCollection other = save("docs", KnowledgeScope.PROJECT, OTHER);
    save("docs", KnowledgeScope.PROJECT, APP);

    // Act
    KnowledgeCollection resolved = catalog.resolve(other.id().toString(), APP);

    // Assert
    assertThat(resolved).isEqualTo(other);
  }

  @Test
  void resolve_OtherProjectCollection_Throws() {
    // Arrange
    save("docs", KnowledgeScope.PROJECT, OTHER);

    // Act & Assert
    assertThatThrownBy(() -> catalog.resolve("docs", APP))
        .isInstanceOf(CollectionNotFoundException.class)
        .hasMessageContaining("docs");
  }

  @Test
  void name_TakenInOtherProject_IsAccepted() {
    // Arrange
    save("docs", KnowledgeScope.PROJECT, OTHER);

    // Act
    String name = catalog.name("  docs ", KnowledgeScope.PROJECT, APP);

    // Assert
    assertThat(name).isEqualTo("docs");
  }

  @Test
  void name_TakenInSameScope_Throws() {
    // Arrange
    save("notes", KnowledgeScope.GLOBAL, null);

    // Act & Assert
    assertThatThrownBy(() -> catalog.name("notes", KnowledgeScope.GLOBAL, null))
        .isInstanceOf(InvalidCollectionNameException.class)
        .hasMessageContaining("taken");
  }

  @Test
  void name_NotSlug_Throws() {
    // Act & Assert
    assertThatThrownBy(() -> catalog.name("My Notes", KnowledgeScope.GLOBAL, null))
        .isInstanceOf(InvalidCollectionNameException.class);
    assertThatThrownBy(() -> catalog.name("a".repeat(49), KnowledgeScope.GLOBAL, null))
        .isInstanceOf(InvalidCollectionNameException.class);
  }

  private KnowledgeCollection save(String name, KnowledgeScope scope, @Nullable Path project) {
    KnowledgeCollection collection = new KnowledgeCollection(KnowledgeCollectionId.newId(), name,
        scope, project, List.of(KnowledgeSource.folder(Path.of("/data"))), QWEN,
        ChunkingPolicy.DEFAULT, true);
    port.save(collection);
    return collection;
  }
}
