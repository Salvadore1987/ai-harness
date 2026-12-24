package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.AddMemoryCommand;
import dev.localllm.harness.application.dto.command.DeleteMemoryCommand;
import dev.localllm.harness.application.dto.command.ExportMemoryCommand;
import dev.localllm.harness.application.dto.command.ForgetModelMemoryCommand;
import dev.localllm.harness.application.dto.command.UpdateMemoryCommand;
import dev.localllm.harness.application.dto.query.ListMemoryCriteria;
import dev.localllm.harness.application.dto.result.ExportedMemoryResult;
import dev.localllm.harness.application.dto.result.MemoryChangeResult;
import dev.localllm.harness.application.dto.result.MemoryEntryResult;
import dev.localllm.harness.application.exception.AmbiguousMemoryReferenceException;
import dev.localllm.harness.application.exception.InvalidMemoryTextException;
import dev.localllm.harness.application.exception.MemoryEntryNotFoundException;
import dev.localllm.harness.application.exception.MemoryRequiresProjectException;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.InMemoryAnswerFilePort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.RecordingMemoryRendererPort;
import dev.localllm.harness.application.fixture.RecordingTurnOutputPort;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.AgentMemory;
import dev.localllm.harness.application.model.MemoryChangeAction;
import dev.localllm.harness.application.model.MemoryDocument;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MemoryServicesTest {

  private static final Path APP = Path.of("/work/app");
  private static final Path OTHER = Path.of("/work/other");
  private static final Instant NOW = Instant.parse("2026-12-18T12:00:00Z");
  private static final Instant EARLIER = Instant.parse("2026-12-01T09:00:00Z");

  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final MemoryCatalog catalog = memory.catalog();
  private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
  private final TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
  private final AddMemoryService add = new AddMemoryService(catalog, clock, mapper);
  private final UpdateMemoryService update =
      new UpdateMemoryService(catalog, clock, mapper);
  private final DeleteMemoryService delete = new DeleteMemoryService(catalog, memory, mapper);
  private final ListMemoryQueryService list = new ListMemoryQueryService(catalog, mapper);
  private final RecordingMemoryRendererPort renderer = new RecordingMemoryRendererPort();
  private final InMemoryAnswerFilePort files = new InMemoryAnswerFilePort();
  private final ExportMemoryService export =
      new ExportMemoryService(catalog, renderer, files, clock, mapper);

  @Test
  void add_ProjectEntry_StoresTrimmedTextWithItsProject() {
    // Act
    MemoryEntryResult result =
        add.execute(new AddMemoryCommand(MemoryScope.PROJECT, APP, "  Тесты: ./gradlew test \n",
            null));

    // Assert
    assertThat(result.text()).isEqualTo("Тесты: ./gradlew test");
    assertThat(result.scope()).isEqualTo(MemoryScope.PROJECT);
    assertThat(result.project()).isEqualTo(APP);
    assertThat(result.createdAt()).isEqualTo(NOW).isEqualTo(result.updatedAt());
    assertThat(result.id()).hasSize(36).endsWith(result.shortId());
    assertThat(result.shortId()).hasSize(MemoryId.SHORT_LENGTH);
    assertThat(memory.findAll()).singleElement().extracting(MemoryEntry::project).isEqualTo(APP);
  }

  @Test
  void add_GlobalEntry_HasNoProject() {
    // Act
    MemoryEntryResult result =
        add.execute(new AddMemoryCommand(MemoryScope.GLOBAL, APP, "Отвечай по-русски", null));

    // Assert
    assertThat(result.project()).isNull();
  }

  @Test
  void add_ProjectEntryInChat_ThrowsMemoryRequiresProject() {
    // Act & Assert
    assertThatThrownBy(() -> add.execute(
        new AddMemoryCommand(MemoryScope.PROJECT, FakeInstructionsPort.CHATS, "факт", null)))
        .isInstanceOf(MemoryRequiresProjectException.class);
    assertThat(memory.findAll()).isEmpty();
  }

  @Test
  void add_BlankOrTooLongText_ThrowsInvalidMemoryText() {
    // Act & Assert
    assertThatThrownBy(() -> add.execute(new AddMemoryCommand(MemoryScope.GLOBAL, APP, "  ", null)))
        .isInstanceOf(InvalidMemoryTextException.class);
    assertThatThrownBy(() -> add.execute(new AddMemoryCommand(MemoryScope.GLOBAL, APP,
        "x".repeat(MemoryCatalog.MAX_TEXT_LENGTH + 1), null)))
        .isInstanceOf(InvalidMemoryTextException.class);
    assertThat(memory.findAll()).isEmpty();
  }

  @Test
  void list_ForProject_ReturnsGlobalThenOwnProjectOnly() {
    // Arrange
    MemoryEntry own = stored(MemoryScope.PROJECT, APP, "app");
    stored(MemoryScope.PROJECT, OTHER, "other");
    MemoryEntry global = stored(MemoryScope.GLOBAL, null, "global");

    // Act
    List<MemoryEntryResult> result = list.execute(new ListMemoryCriteria(APP));

    // Assert
    assertThat(result).extracting(MemoryEntryResult::id)
        .containsExactly(global.id().toString(), own.id().toString());
  }

  @Test
  void list_InChat_ReturnsOnlyGlobal() {
    // Arrange
    stored(MemoryScope.PROJECT, APP, "app");
    stored(MemoryScope.GLOBAL, null, "global");

    // Act
    List<MemoryEntryResult> result =
        list.execute(new ListMemoryCriteria(FakeInstructionsPort.CHATS));

    // Assert
    assertThat(result).extracting(MemoryEntryResult::text).containsExactly("global");
  }

  @Test
  void list_Everything_ReturnsGlobalThenProjectsByPath() {
    // Arrange
    stored(MemoryScope.PROJECT, OTHER, "other");
    stored(MemoryScope.PROJECT, APP, "app");
    stored(MemoryScope.GLOBAL, null, "global");

    // Act
    List<MemoryEntryResult> result = list.execute(new ListMemoryCriteria(null));

    // Assert
    assertThat(result).extracting(MemoryEntryResult::text)
        .containsExactly("global", "app", "other");
  }

  @Test
  void update_ByShortId_ChangesTextAndKeepsCreationTime() {
    // Arrange
    MemoryEntry entry = stored(MemoryScope.GLOBAL, null, "старое");

    // Act
    MemoryEntryResult result = update.execute(
        new UpdateMemoryCommand(entry.id().shortId().toUpperCase(Locale.ROOT), "новое"));

    // Assert
    assertThat(result.text()).isEqualTo("новое");
    assertThat(result.createdAt()).isEqualTo(EARLIER);
    assertThat(result.updatedAt()).isEqualTo(NOW);
    assertThat(memory.findAll()).singleElement().extracting(MemoryEntry::text)
        .isEqualTo("новое");
  }

  @Test
  void delete_ByFullId_RemovesEntryAndReturnsIt() {
    // Arrange
    MemoryEntry entry = stored(MemoryScope.GLOBAL, null, "факт");
    MemoryEntry kept = stored(MemoryScope.GLOBAL, null, "другой");

    // Act
    MemoryEntryResult result =
        delete.execute(new DeleteMemoryCommand(" " + entry.id() + " "));

    // Assert
    assertThat(result.text()).isEqualTo("факт");
    assertThat(memory.findAll()).containsExactly(kept);
  }

  @Test
  void delete_UnknownReference_ThrowsMemoryEntryNotFound() {
    // Arrange
    stored(MemoryScope.GLOBAL, null, "факт");

    // Act & Assert
    assertThatThrownBy(() -> delete.execute(new DeleteMemoryCommand("deadbeef")))
        .isInstanceOf(MemoryEntryNotFoundException.class)
        .hasMessageContaining("deadbeef");
  }

  @Test
  void delete_ShortIdSharedByTwoEntries_ThrowsAmbiguous() {
    // Arrange
    memory.save(entry("01000000-0000-7000-8000-0000deadbeef", "a"));
    memory.save(entry("02000000-0000-7000-8000-0000deadbeef", "b"));

    // Act & Assert
    assertThatThrownBy(() -> delete.execute(new DeleteMemoryCommand("deadbeef")))
        .isInstanceOf(AmbiguousMemoryReferenceException.class);
    assertThat(memory.findAll()).hasSize(2);
  }

  @Test
  void export_ForProjectWithoutPath_RendersVisibleEntriesWithoutWritingFile() {
    // Arrange
    MemoryEntry global = stored(MemoryScope.GLOBAL, null, "global");
    stored(MemoryScope.PROJECT, OTHER, "other");

    // Act
    ExportedMemoryResult result = export.execute(new ExportMemoryCommand(APP, APP, null));

    // Assert
    assertThat(result).isEqualTo(
        new ExportedMemoryResult(RecordingMemoryRendererPort.DOCUMENT, null));
    assertThat(renderer.rendered()).containsExactly(
        new MemoryDocument(List.of(global), APP, NOW));
    assertThat(files.files()).isEmpty();
  }

  @Test
  void export_EverythingToRelativePath_WritesFileUnderBaseDirectory() {
    // Arrange
    stored(MemoryScope.PROJECT, OTHER, "other");

    // Act
    ExportedMemoryResult result =
        export.execute(new ExportMemoryCommand(null, APP, "docs/memory.md"));

    // Assert
    assertThat(result.file()).isEqualTo(APP.resolve("docs/memory.md"));
    assertThat(files.files()).containsKey(APP.resolve("docs/memory.md"));
    assertThat(renderer.rendered().getFirst().project()).isNull();
    assertThat(renderer.rendered().getFirst().entries()).hasSize(1);
  }

  @Test
  void export_BlankPath_NamesFileAfterMemory() {
    // Act
    ExportedMemoryResult result = export.execute(new ExportMemoryCommand(APP, APP, ""));

    // Assert
    assertThat(result.file()).isNotNull();
    assertThat(result.file().getFileName().toString()).startsWith("memory-").endsWith(".md");
  }

  private MemoryEntry stored(MemoryScope scope, Path project, String text) {
    return stored(scope, project, text, null);
  }

  private MemoryEntry stored(MemoryScope scope, Path project, String text, String agent) {
    MemoryEntry entry =
        new MemoryEntry(MemoryId.newId(), scope, project, text, EARLIER, EARLIER, agent);
    memory.save(entry);
    return entry;
  }

  private static MemoryEntry entry(String id, String text) {
    return new MemoryEntry(new MemoryId(UUID.fromString(id)), MemoryScope.GLOBAL, null,
        text, EARLIER, EARLIER, null);
  }

  @Test
  void saveModelMemory_ValidText_SavesAndReportsChange() {
    // Arrange
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    SaveModelMemoryService service = new SaveModelMemoryService(add, output, mapper);

    // Act
    MemoryEntryResult entry = service.execute(
        new AddMemoryCommand(MemoryScope.PROJECT, APP, "Тесты: ./gradlew test", null));

    // Assert
    assertThat(memory.findAll()).hasSize(1);
    assertThat(output.memoryChanges())
        .containsExactly(new MemoryChangeResult(MemoryChangeAction.SAVED, entry));
  }

  @Test
  void saveModelMemory_BlankText_ThrowsAndReportsNothing() {
    // Arrange
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    SaveModelMemoryService service = new SaveModelMemoryService(add, output, mapper);

    // Act / Assert
    assertThatThrownBy(() -> service.execute(
        new AddMemoryCommand(MemoryScope.GLOBAL, APP, "  ", null)))
        .isInstanceOf(InvalidMemoryTextException.class);
    assertThat(output.memoryChanges()).isEmpty();
  }

  @Test
  void forgetModelMemory_ByShortId_RemovesAndReportsChange() {
    // Arrange
    MemoryEntry stored = stored(MemoryScope.GLOBAL, null, "Отвечай кратко");
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    ForgetModelMemoryService service =
        new ForgetModelMemoryService(catalog, delete, output, mapper);

    // Act
    MemoryEntryResult entry = service.execute(
        new ForgetModelMemoryCommand(stored.id().shortId(), null));

    // Assert
    assertThat(memory.findAll()).isEmpty();
    assertThat(output.memoryChanges()).extracting(MemoryChangeResult::action)
        .containsExactly(MemoryChangeAction.FORGOTTEN);
    assertThat(entry.text()).isEqualTo("Отвечай кратко");
  }

  @Test
  void agentMemory_ChatAndAgents_SeeOnlyTheirOwnEntries() {
    // Arrange
    MemoryEntry shared = stored(MemoryScope.GLOBAL, null, "shared");
    MemoryEntry everywhere = stored(MemoryScope.GLOBAL, null, "everywhere", "lead");
    MemoryEntry inApp = stored(MemoryScope.PROJECT, APP, "in app", "lead");
    stored(MemoryScope.PROJECT, OTHER, "in other", "lead");
    MemoryEntry another = stored(MemoryScope.GLOBAL, null, "another", "coder");

    // Act & Assert
    assertThat(catalog.visible(APP)).containsExactly(shared);
    assertThat(catalog.ofAgent(new AgentMemory("lead", MemoryScope.GLOBAL), APP))
        .containsExactly(everywhere);
    assertThat(catalog.ofAgent(new AgentMemory("lead", MemoryScope.PROJECT), APP))
        .containsExactly(inApp);
    assertThat(catalog.ofAgent(
        new AgentMemory("lead", MemoryScope.PROJECT), FakeInstructionsPort.CHATS)).isEmpty();
    assertThat(catalog.withAgents(APP)).containsExactly(shared, another, everywhere, inApp);
  }

  @Test
  void saveModelMemory_OfAgent_KeepsItsNameAndTellsTheChatNothing() {
    // Arrange
    RecordingTurnOutputPort output = new RecordingTurnOutputPort();
    SaveModelMemoryService service = new SaveModelMemoryService(add, output, mapper);

    // Act
    MemoryEntryResult saved = service.execute(
        new AddMemoryCommand(MemoryScope.PROJECT, APP, "факт", "lead"));
    MemoryEntryResult updated = update.execute(new UpdateMemoryCommand(saved.id(), "новый"));

    // Assert
    assertThat(updated.agent()).isEqualTo("lead");
    assertThat(memory.findAll()).singleElement().extracting(MemoryEntry::agent)
        .isEqualTo("lead");
    assertThat(output.memoryChanges()).isEmpty();
  }

  @Test
  void forgetModelMemory_EntryOfAnotherMemory_IsNotFound() {
    // Arrange
    MemoryEntry shared = stored(MemoryScope.GLOBAL, null, "shared");
    MemoryEntry own = stored(MemoryScope.GLOBAL, null, "own", "lead");
    ForgetModelMemoryService service =
        new ForgetModelMemoryService(catalog, delete, new RecordingTurnOutputPort(), mapper);

    // Act & Assert
    assertThatThrownBy(() -> service.execute(
        new ForgetModelMemoryCommand(shared.id().toString(), "lead")))
        .isInstanceOf(MemoryEntryNotFoundException.class);
    assertThatThrownBy(() -> service.execute(
        new ForgetModelMemoryCommand(own.id().toString(), "coder")))
        .isInstanceOf(MemoryEntryNotFoundException.class);
    assertThatThrownBy(() -> service.execute(
        new ForgetModelMemoryCommand(own.id().toString(), null)))
        .isInstanceOf(MemoryEntryNotFoundException.class);
    service.execute(new ForgetModelMemoryCommand(own.id().shortId(), "lead"));
    assertThat(memory.findAll()).containsExactly(shared);
  }
}
