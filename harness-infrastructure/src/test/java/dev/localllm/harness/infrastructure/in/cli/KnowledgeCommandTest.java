package dev.localllm.harness.infrastructure.in.cli;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;

import org.jline.terminal.Terminal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import picocli.CommandLine;

import dev.localllm.harness.application.model.ChatChunk;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.infrastructure.in.cli.handlers.PicocliExceptionHandler;
import dev.localllm.harness.infrastructure.in.shared.SessionState;

class KnowledgeCommandTest {

  private final CliTestContext context = new CliTestContext();
  private final SessionState session = context.session();

  @BeforeEach
  void putDocuments() {
    context.documents.put(CliTestContext.CWD.resolve("docs"), "a.md", "Первый документ");
    context.documents.put(CliTestContext.CWD.resolve("docs"), "b.md", "Второй документ");
    context.documents.put(CliTestContext.CWD.resolve("my notes"), "n.md", "Заметка");
  }

  @Test
  void kb_AddIndexAndList_IndexesFolderOfTheSessionDirectory() {
    // Act
    slash("/kb add docs docs");
    slash("/kb index docs");
    slash("/kb");

    // Assert
    KnowledgeCollection collection = context.knowledge.findAll().getFirst();
    assertThat(collection.scope()).isEqualTo(KnowledgeScope.GLOBAL);
    assertThat(context.vectors.documents(collection.id())).hasSize(2);
    assertThat(context.terminal.plainText())
        .contains("Создана коллекция docs (общая)")
        .contains("Проиндексирована коллекция docs: обработано документов — 2")
        .contains("База знаний включена")
        .containsPattern("docs +общая +2 +qwen3-embedding:0.6b +включена +/work/project/docs");
  }

  @Test
  void kb_AddProjectWithQuotedPath_CreatesProjectCollection() {
    // Act
    slash("/kb add --project notes \"my notes\"");

    // Assert
    KnowledgeCollection collection = context.knowledge.findAll().getFirst();
    assertThat(collection.project()).isEqualTo(CliTestContext.CWD);
    assertThat(collection.sources()).extracting(KnowledgeSource::location)
        .containsExactly("/work/project/my notes");
  }

  @Test
  void kb_AddToExistingCollection_AddsSources() {
    // Arrange
    slash("/kb add docs docs");

    // Act
    slash("/kb add docs \"my notes\"");

    // Assert
    assertThat(context.knowledge.findAll()).singleElement()
        .satisfies(collection -> assertThat(collection.sources()).hasSize(2));
    assertThat(context.terminal.plainText()).contains("Источники добавлены в коллекцию docs");
  }

  @Test
  void kb_AddGlobalHiddenByProjectCollection_LeavesProjectCollectionAlone() {
    // Arrange
    slash("/kb add --project docs docs");

    // Act
    slash("/kb add docs \"my notes\"");

    // Assert
    assertThat(context.knowledge.findAll()).hasSize(2)
        .allSatisfy(collection -> assertThat(collection.sources()).hasSize(1));
  }

  @Test
  void kb_IndexInterrupted_StopsAfterTheDocument() {
    // Arrange
    slash("/kb add docs docs");
    context.embedding.onEmbed(() -> context.terminal.terminal().raise(Terminal.Signal.INT));

    // Act
    int exitCode = shell("index", "docs");

    // Assert
    assertThat(exitCode).isOne();
    assertThat(context.terminal.plainText())
        .contains("Индексация остановлена, docs: обработано документов — 1");
  }

  @Test
  void kb_Search_PrintsHitsOfTheQueryAsTyped() {
    // Arrange
    context.vectors.found(context.knowledge.global("docs", true), "Найденный текст", 0.9);

    // Act
    slash("/kb search --что такое \"CAP\"?");

    // Assert
    assertThat(context.terminal.plainText()).contains("[docs]", "0.90", "    Найденный текст");
  }

  @Test
  void kb_ExportAndImport_CreatesCollectionWithFreeName() {
    // Arrange
    slash("/kb add docs docs");
    slash("/kb index docs");

    // Act
    slash("/kb export docs out.zip --format BUNDLE --no-vectors");
    slash("/kb import out.zip");

    // Assert
    assertThat(context.knowledge.findAll()).extracting(KnowledgeCollection::name)
        .containsExactly("docs", "docs-2");
    assertThat(context.terminal.plainText())
        .contains("Файл выгрузки содержит текст документов")
        .contains("выгружена в /work/project/out.zip: фрагментов — 2, без векторов")
        .contains("Загружена коллекция docs-2: документов — 2, фрагментов — 2, "
            + "векторы посчитаны заново");
  }

  @Test
  void kb_ImportInterrupted_CreatesNothingAndClearsTheInterruption() {
    // Arrange
    slash("/kb add docs docs");
    slash("/kb index docs");
    slash("/kb export docs out.zip --no-vectors");
    context.embedding.onEmbed(() -> {
      context.terminal.terminal().raise(Terminal.Signal.INT);
      if (Thread.currentThread().isInterrupted()) {
        throw new CancellationException("Embedding was cancelled");
      }
    });

    // Act
    int exitCode = shell("import", "out.zip");

    // Assert
    assertThat(exitCode).isOne();
    assertThat(Thread.currentThread().isInterrupted()).isFalse();
    assertThat(context.knowledge.findAll()).hasSize(1);
    assertThat(context.terminal.plainText()).contains("Загрузка остановлена");
  }

  @Test
  void kb_RemoveDeclined_KeepsCollection() {
    // Arrange
    context.knowledge.global("docs", true);
    context.prompt = FakeConsolePrompt.answering("n");

    // Act
    slash("/kb remove docs");

    // Assert
    assertThat(context.knowledge.findAll()).hasSize(1);
    assertThat(context.terminal.plainText()).contains("Отменено");
  }

  @Test
  void kb_RemoveConfirmed_DeletesCollection() {
    // Arrange
    context.knowledge.global("docs", true);
    context.prompt = FakeConsolePrompt.answering("да");

    // Act
    slash("/kb remove docs");

    // Assert
    assertThat(context.knowledge.findAll()).isEmpty();
  }

  @Test
  void kb_Off_SwitchesSession() {
    // Act
    slash("/kb off");

    // Assert
    assertThat(session.isKnowledgeEnabled()).isFalse();
    assertThat(context.terminal.plainText()).contains("База знаний выключена для этой сессии");
  }

  @Test
  void kb_WrongArguments_PrintUsage() {
    // Act
    slash("/kb add docs");
    slash("/kb nonsense");

    // Assert
    assertThat(context.knowledge.findAll()).isEmpty();
    assertThat(context.terminal.plainText().split("Формат: /kb", -1)).hasSize(3);
  }

  @Test
  void kb_Failures_AreExplained() {
    // Arrange
    KnowledgeCollection other = new KnowledgeCollection(context.knowledge.global("old", true),
        "old", KnowledgeScope.GLOBAL, null, List.of(),
        new EmbeddingProfile("ollama", "bge-m3", 4, "", ""),
        context.knowledge.findAll().getFirst().chunking(), true);
    context.knowledge.save(other);

    // Act
    slash("/kb index missing");
    slash("/kb add docs nowhere");
    slash("/kb add Docs docs");
    slash("/kb search вопрос");

    // Assert
    assertThat(context.terminal.plainText())
        .contains("✗ Нет коллекции missing")
        .contains("✗ Нет папки или файла /work/project/nowhere")
        .contains("✗ Имя коллекции занято или неверно")
        .contains("✗ Коллекция old проиндексирована другой моделью эмбеддингов");
  }

  @Test
  void argumentCompletions_AfterSubcommand_OfferCollectionNames() {
    // Arrange
    context.knowledge.global("docs", true);
    SlashCommandDispatcher dispatcher = context.dispatcher();

    // Act & Assert
    assertThat(dispatcher.argumentCompletions(session, "/kb")).contains("index", "export");
    assertThat(dispatcher.argumentCompletions(session, "/kb index")).containsExactly("docs");
    assertThat(dispatcher.argumentCompletions(session, "/kb search")).isEmpty();
  }

  @Test
  void execute_NoKnowledgeFlag_StoresTheSwitchOffForTheSession() {
    // Arrange
    context.chatModel.respondWith(new ChatChunk.Content("hi"));
    context.knowledge.global("docs", true);

    // Act
    int exitCode = new CommandLine(context.command()).execute("--no-knowledge", "-p", "hi");

    // Assert
    assertThat(exitCode).isZero();
    assertThat(context.catalog.list(Path.of("").toAbsolutePath())).singleElement()
        .satisfies(stored -> assertThat(
            context.sessionSettings.knowledgeEnabled(stored.sessionId())).contains(false));
  }

  private void slash(String line) {
    context.dispatcher().dispatch(line, session);
  }

  private int shell(String... arguments) {
    List<String> all = new ArrayList<>(
        List.of("--cwd", CliTestContext.CWD.toString()));
    all.addAll(List.of(arguments));
    return new CommandLine(context.knowledgeCommand())
        .setExecutionExceptionHandler(new PicocliExceptionHandler(context.reporter))
        .execute(all.toArray(String[]::new));
  }
}
