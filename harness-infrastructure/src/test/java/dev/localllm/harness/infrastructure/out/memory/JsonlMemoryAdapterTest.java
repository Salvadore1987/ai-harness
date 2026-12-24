package dev.localllm.harness.infrastructure.out.memory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.memory.mapper.JsonlMemoryLineMapper;

import static org.assertj.core.api.Assertions.assertThat;

class JsonlMemoryAdapterTest {

  private static final Instant CREATED = Instant.parse("2026-12-18T10:00:00Z");
  private static final Instant CHANGED = Instant.parse("2026-12-18T11:00:00Z");
  private static final Path PROJECT = Path.of("/work/app");

  @TempDir
  private Path home;
  private long entries;

  @Test
  void findAll_SavedEntries_RestoresThemInCreationOrder() {
    // Arrange
    JsonlMemoryAdapter adapter = adapter();
    MemoryEntry project = entry(MemoryScope.PROJECT, PROJECT, "Тесты: ./gradlew test");
    MemoryEntry global = entry(MemoryScope.GLOBAL, null, "Отвечай по-русски");
    adapter.save(project);
    adapter.save(global);

    // Act
    List<MemoryEntry> entries = adapter().findAll();

    // Assert
    assertThat(entries).containsExactly(project, global);
  }

  @Test
  void findAll_UpdatedAndDeletedEntries_LastLineOfEachIdWins() throws IOException {
    // Arrange
    JsonlMemoryAdapter adapter = adapter();
    MemoryEntry kept = entry(MemoryScope.GLOBAL, null, "старое");
    MemoryEntry removed = entry(MemoryScope.GLOBAL, null, "удалить");
    adapter.save(kept);
    adapter.save(removed);
    adapter.save(kept.withText("новое", CHANGED));
    adapter.delete(removed.id());

    // Act
    List<MemoryEntry> entries = adapter.findAll();

    // Assert
    assertThat(entries).containsExactly(kept.withText("новое", CHANGED));
    assertThat(lines()).hasSize(4).last().asString()
        .isEqualTo("{\"id\":\"" + removed.id() + "\",\"deleted\":true}");
  }

  @Test
  void findAll_CorruptedAndIncompleteLines_AreSkipped() throws IOException {
    // Arrange
    JsonlMemoryAdapter adapter = adapter();
    MemoryEntry entry = entry(MemoryScope.GLOBAL, null, "факт");
    adapter.save(entry);
    Files.writeString(file(), "{not json\n{\"id\":\"" + MemoryId.newId() + "\"}\n\n",
        StandardCharsets.UTF_8, StandardOpenOption.APPEND);

    // Act
    List<MemoryEntry> entries = adapter.findAll();

    // Assert
    assertThat(entries).containsExactly(entry);
  }

  @Test
  void save_MostLinesOutdated_RewritesFileWithCurrentEntriesOnly() throws IOException {
    // Arrange
    JsonlMemoryAdapter adapter = adapter();
    MemoryEntry entry = entry(MemoryScope.GLOBAL, null, "v0");
    adapter.save(entry);

    // Act
    for (int i = 1; i < JsonlMemoryAdapter.REWRITE_MIN_LINES; i++) {
      adapter.save(entry.withText("v" + i, CHANGED));
    }

    // Assert
    assertThat(lines()).hasSize(1);
    assertThat(adapter.findAll()).singleElement().extracting(MemoryEntry::text)
        .isEqualTo("v" + (JsonlMemoryAdapter.REWRITE_MIN_LINES - 1));
  }

  @Test
  void findAll_WriteOfAnotherAdapter_IsVisible() {
    // Arrange
    MemoryEntry entry = entry(MemoryScope.GLOBAL, null, "факт");
    adapter().save(entry);

    // Act
    List<MemoryEntry> entries = adapter().findAll();

    // Assert
    assertThat(entries).containsExactly(entry);
  }

  @Test
  void findAll_NoFile_IsEmpty() {
    // Act
    List<MemoryEntry> entries = adapter().findAll();

    // Assert
    assertThat(entries).isEmpty();
    assertThat(file()).doesNotExist();
  }

  @Test
  void findAll_FileOfAnOlderVersion_ReadsSharedEntries() throws IOException {
    // Arrange
    Files.writeString(file(), "{\"id\":\"" + MemoryId.newId() + "\",\"scope\":\"GLOBAL\","
        + "\"text\":\"факт\",\"createdAt\":\"2026-10-01T10:00:00Z\","
        + "\"updatedAt\":\"2026-10-01T10:00:00Z\"}\n", StandardCharsets.UTF_8);

    // Act
    List<MemoryEntry> entries = adapter().findAll();

    // Assert
    assertThat(entries).singleElement().extracting(MemoryEntry::agent).isNull();
  }

  @Test
  void save_RewrittenFile_KeepsTheAgentOfAnEntry() throws IOException {
    // Arrange
    JsonlMemoryAdapter adapter = adapter();
    MemoryEntry entry = new MemoryEntry(
        MemoryId.newId(), MemoryScope.GLOBAL, null, "v0", CREATED, CREATED, "lead");

    // Act
    for (int i = 0; i < JsonlMemoryAdapter.REWRITE_MIN_LINES; i++) {
      adapter.save(entry.withText("v" + i, CHANGED));
    }

    // Assert
    assertThat(lines()).hasSize(1);
    assertThat(adapter.findAll()).singleElement().extracting(MemoryEntry::agent)
        .isEqualTo("lead");
  }

  @Test
  void save_AgentsInParallel_LosesNothing() {
    // Arrange
    JsonlMemoryAdapter adapter = adapter();
    List<MemoryEntry> saved = IntStream.range(0, 40).mapToObj(i -> new MemoryEntry(
        MemoryId.newId(), MemoryScope.GLOBAL, null, "fact " + i, CREATED, CREATED,
        "agent-" + i % 4)).toList();

    // Act
    try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
      saved.forEach(entry -> threads.execute(() -> adapter.save(entry)));
    }

    // Assert
    assertThat(adapter.findAll()).containsExactlyInAnyOrderElementsOf(saved);
  }

  private JsonlMemoryAdapter adapter() {
    return new JsonlMemoryAdapter(TestProperties.create(home, false), JsonMapper.builder().build(),
        Mappers.getMapper(JsonlMemoryLineMapper.class));
  }

  private Path file() {
    return home.resolve("memory.jsonl");
  }

  private List<String> lines() throws IOException {
    return Files.readAllLines(file(), StandardCharsets.UTF_8);
  }

  /** Each entry is a second younger than the previous one, so the order never depends on ids. */
  private MemoryEntry entry(MemoryScope scope, Path project, String text) {
    Instant created = CREATED.plusSeconds(entries++);
    return new MemoryEntry(MemoryId.newId(), scope, project, text, created, created, null);
  }
}
