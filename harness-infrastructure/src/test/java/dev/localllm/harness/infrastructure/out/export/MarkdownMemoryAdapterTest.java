package dev.localllm.harness.infrastructure.out.export;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.model.MemoryDocument;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownMemoryAdapterTest {

  private static final Instant SAVED = Instant.parse("2026-12-18T10:00:00Z");
  private static final Instant EXPORTED = Instant.parse("2026-12-18T11:40:00Z");
  private static final Path APP = Path.of("/work/app");

  private final MarkdownMemoryAdapter adapter = new MarkdownMemoryAdapter(ZoneOffset.UTC);

  @Test
  void render_GlobalAndProjectEntries_GroupsThemWithIdsAndTimes() {
    // Arrange
    MemoryDocument document = new MemoryDocument(List.of(
        entry("01000000-0000-7000-8000-00000000a1b2", MemoryScope.GLOBAL, null,
            "Отвечай по-русски"),
        entry("01000000-0000-7000-8000-00000000c3d4", MemoryScope.PROJECT, APP,
            "Сборка:\n./gradlew build")),
        APP, EXPORTED);

    // Act
    String markdown = adapter.render(document);

    // Assert
    assertThat(markdown).isEqualTo("""
        # Память

        | | |
        |---|---|
        | Состав | общая и проекта `/work/app` |
        | Записей | 2 |
        | Экспорт | 2026-12-18 11:40 |

        ## Общая

        - Отвечай по-русски _(0000a1b2, 2026-12-18 10:00)_

        ## Проект `/work/app`

        - Сборка:
          ./gradlew build _(0000c3d4, 2026-12-18 10:00)_
        """);
  }

  @Test
  void render_EntriesOfAgents_HaveTheirOwnSections() {
    // Act
    String markdown = adapter.render(new MemoryDocument(List.of(
        new MemoryEntry(MemoryId.newId(), MemoryScope.GLOBAL, null, "a", SAVED, SAVED, "lead"),
        new MemoryEntry(MemoryId.newId(), MemoryScope.PROJECT, APP, "b", SAVED, SAVED, "lead")),
        null, EXPORTED));

    // Assert
    assertThat(markdown)
        .containsSubsequence("## Агент `lead`\n", "## Агент `lead`, проект `/work/app`\n");
  }

  @Test
  void render_WholeEmptyMemory_SaysThereAreNoEntries() {
    // Act
    String markdown = adapter.render(new MemoryDocument(List.of(), null, EXPORTED));

    // Assert
    assertThat(markdown).contains("| Состав | вся память |", "| Записей | 0 |")
        .endsWith("\n\nЗаписей нет.\n");
  }

  private static MemoryEntry entry(String id, MemoryScope scope, Path project, String text) {
    return new MemoryEntry(new MemoryId(UUID.fromString(id)), scope, project, text, SAVED, SAVED,
        null);
  }
}
