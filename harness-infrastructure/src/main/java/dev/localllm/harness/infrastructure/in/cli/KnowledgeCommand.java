package dev.localllm.harness.infrastructure.in.cli;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import org.jline.terminal.Terminal;
import org.jline.utils.InfoCmp.Capability;
import org.jspecify.annotations.Nullable;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import picocli.CommandLine.Command;
import picocli.CommandLine.ExitCode;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import dev.localllm.harness.application.dto.result.ExportedCollectionResult;
import dev.localllm.harness.application.dto.result.ImportedCollectionResult;
import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.dto.result.KnowledgeCollectionResult;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.dto.result.KnowledgeSourceResult;
import dev.localllm.harness.application.model.KnowledgeExportFormat;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.port.in.CancelIndexingUseCase;
import dev.localllm.harness.application.port.in.CreateCollectionUseCase;
import dev.localllm.harness.application.port.in.DeleteCollectionUseCase;
import dev.localllm.harness.application.port.in.ExportCollectionUseCase;
import dev.localllm.harness.application.port.in.ImportCollectionUseCase;
import dev.localllm.harness.application.port.in.IndexCollectionUseCase;
import dev.localllm.harness.application.port.in.ListCollectionsQuery;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.in.UpdateCollectionUseCase;
import dev.localllm.harness.infrastructure.in.cli.mapper.KnowledgeCliMapper;
import dev.localllm.harness.infrastructure.in.shared.HarnessSubcommand;

/**
 * {@code harness kb}: the collections of the knowledge base; without a subcommand it lists
 * them. {@code /kb} of the REPL runs the same subcommands in the directory of the session.
 */
@Component
@Order(5)
@Command(
    name = "kb",
    mixinStandardHelpOptions = true,
    description = "Knowledge base: list, add, index, search, export, import, remove.")
public class KnowledgeCommand implements Callable<Integer>, HarnessSubcommand {

  private static final Set<String> YES = Set.of("y", "yes", "д", "да");
  private static final int PREVIEW_LINES = 3;
  private static final int MAX_LINE_LENGTH = 160;

  @Option(names = "--cwd",
      description = "Directory whose project collections are used, defaults to the current one.")
  private @Nullable Path workingDirectory;

  private final ListCollectionsQuery listCollectionsQuery;
  private final CreateCollectionUseCase createCollectionUseCase;
  private final UpdateCollectionUseCase updateCollectionUseCase;
  private final DeleteCollectionUseCase deleteCollectionUseCase;
  private final IndexCollectionUseCase indexCollectionUseCase;
  private final CancelIndexingUseCase cancelIndexingUseCase;
  private final SearchKnowledgeQuery searchKnowledgeQuery;
  private final ExportCollectionUseCase exportCollectionUseCase;
  private final ImportCollectionUseCase importCollectionUseCase;
  private final KnowledgeCliMapper mapper;
  private final ConsolePrompt prompt;
  private final Terminal terminal;

  /**
   * Creates the command.
   *
   * @param listCollectionsQuery lists the collections
   * @param createCollectionUseCase creates a collection
   * @param updateCollectionUseCase adds sources to a collection
   * @param deleteCollectionUseCase deletes a collection
   * @param indexCollectionUseCase indexes a collection
   * @param cancelIndexingUseCase stops the indexing on Ctrl+C
   * @param searchKnowledgeQuery searches the collections
   * @param exportCollectionUseCase exports a collection
   * @param importCollectionUseCase imports a bundle
   * @param mapper builds commands and queries
   * @param prompt asks for confirmation
   * @param terminal terminal to print to
   */
  public KnowledgeCommand(ListCollectionsQuery listCollectionsQuery,
      CreateCollectionUseCase createCollectionUseCase,
      UpdateCollectionUseCase updateCollectionUseCase,
      DeleteCollectionUseCase deleteCollectionUseCase,
      IndexCollectionUseCase indexCollectionUseCase, CancelIndexingUseCase cancelIndexingUseCase,
      SearchKnowledgeQuery searchKnowledgeQuery, ExportCollectionUseCase exportCollectionUseCase,
      ImportCollectionUseCase importCollectionUseCase, KnowledgeCliMapper mapper,
      ConsolePrompt prompt, Terminal terminal) {
    this.listCollectionsQuery = listCollectionsQuery;
    this.createCollectionUseCase = createCollectionUseCase;
    this.updateCollectionUseCase = updateCollectionUseCase;
    this.deleteCollectionUseCase = deleteCollectionUseCase;
    this.indexCollectionUseCase = indexCollectionUseCase;
    this.cancelIndexingUseCase = cancelIndexingUseCase;
    this.searchKnowledgeQuery = searchKnowledgeQuery;
    this.exportCollectionUseCase = exportCollectionUseCase;
    this.importCollectionUseCase = importCollectionUseCase;
    this.mapper = mapper;
    this.prompt = prompt;
    this.terminal = terminal;
  }

  @Override
  public Integer call() {
    return list();
  }

  /**
   * {@code kb list}: the collections the directory sees.
   *
   * @return exit code
   */
  @Command(name = "list", mixinStandardHelpOptions = true,
      description = "List the global collections and those of the project.")
  public int list() {
    List<KnowledgeCollectionResult> collections =
        listCollectionsQuery.execute(mapper.toListCriteria(directory()));
    if (collections.isEmpty()) {
      println("Коллекций нет: kb add <имя> <путь>… создаст первую");
      return ExitCode.OK;
    }
    TextTable table = new TextTable(List.of(TextTable.Column.left("ИМЯ"),
        TextTable.Column.left("ОБЛАСТЬ"), TextTable.Column.right("ДОКУМЕНТОВ"),
        TextTable.Column.left("МОДЕЛЬ"), TextTable.Column.left("СТАТУС"),
        TextTable.Column.left("ИСТОЧНИКИ")));
    for (KnowledgeCollectionResult collection : collections) {
      table.addRow(collection.name(), scope(collection.scope()),
          String.valueOf(collection.documents()), collection.embeddingModel(),
          collection.enabled() ? "включена" : "выключена",
          collection.sources().stream().map(KnowledgeSourceResult::location)
              .collect(Collectors.joining(", ")));
    }
    table.lines().forEach(this::println);
    return ExitCode.OK;
  }

  /**
   * {@code kb add}: creates a collection, or adds sources to the one with this name and scope.
   *
   * @param project whether the collection belongs to the project
   * @param name collection name
   * @param sources folders and files
   * @return exit code
   */
  @Command(name = "add", mixinStandardHelpOptions = true,
      description = "Create a collection, or add folders and files to an existing one.")
  public int add(
      @Option(names = "--project", description = "Only for the sessions of this project.")
      boolean project,
      @Parameters(index = "0", paramLabel = "NAME", description = "Collection name.") String name,
      @Parameters(index = "1..*", arity = "1..*", paramLabel = "PATH",
          description = "Folders and files to index.") List<Path> sources) {
    KnowledgeScope scope = project ? KnowledgeScope.PROJECT : KnowledgeScope.GLOBAL;
    // The last match is the one the name means, as a project collection hides a global one.
    boolean exists = listCollectionsQuery.execute(mapper.toListCriteria(directory())).stream()
        .filter(collection -> collection.name().equals(name))
        .reduce((first, last) -> last)
        .filter(collection -> collection.scope() == scope)
        .isPresent();
    KnowledgeCollectionResult saved = exists
        ? updateCollectionUseCase.execute(mapper.toAddSourcesCommand(name, directory(), sources))
        : createCollectionUseCase.execute(
            mapper.toCreateCommand(name, scope, directory(), sources));
    println((exists ? "Источники добавлены в коллекцию " : "Создана коллекция ") + saved.name()
        + " (" + scope(saved.scope()) + "). Проиндексировать: kb index " + saved.name());
    return ExitCode.OK;
  }

  /**
   * {@code kb index}: indexes new and changed documents; Ctrl+C stops after the current one.
   *
   * @param name collection name
   * @return exit code, a failure if the indexing was stopped
   */
  @Command(name = "index", mixinStandardHelpOptions = true,
      description = "Index the new and changed documents of a collection.")
  public int index(
      @Parameters(paramLabel = "NAME", description = "Collection name.") String name) {
    Terminal.SignalHandler previous = terminal.handle(Terminal.Signal.INT, signal ->
        cancelIndexingUseCase.execute(mapper.toCancelCommand(name, directory())));
    IndexingResult result;
    try {
      result = indexCollectionUseCase.execute(mapper.toIndexCommand(name, directory()));
    } finally {
      terminal.handle(Terminal.Signal.INT, previous);
      clearStatusLine();
    }
    println(String.format(Locale.ROOT,
        "%s %s: обработано документов — %d, фрагментов — %d, без изменений — %d, удалено — %d",
        result.cancelled() ? "⏹ Индексация остановлена," : "Проиндексирована коллекция",
        result.collection(), result.indexed(), result.chunks(), result.unchanged(),
        result.removed()));
    return result.cancelled() ? ExitCode.SOFTWARE : ExitCode.OK;
  }

  /**
   * {@code kb search}: the closest fragments of the enabled collections.
   *
   * @param words the query
   * @return exit code
   */
  @Command(name = "search", mixinStandardHelpOptions = true,
      description = "Search the enabled collections by meaning.")
  public int search(@Parameters(arity = "1..*", paramLabel = "QUERY",
      description = "Question or words.") List<String> words) {
    List<KnowledgeHitResult> hits = searchKnowledgeQuery.execute(
        mapper.toSearchCriteria(directory(), String.join(" ", words)));
    if (hits.isEmpty()) {
      println("Ничего не найдено: нет включённых коллекций или они не проиндексированы");
    }
    for (KnowledgeHitResult hit : hits) {
      println(String.format(Locale.ROOT, "[%s] %s:%d-%d · %.2f%s", hit.collection(),
          hit.source(), hit.startLine(), hit.endLine(), hit.score(),
          hit.title() == null ? "" : " · " + hit.title()));
      hit.text().lines().filter(line -> !line.isBlank()).limit(PREVIEW_LINES)
          .forEach(line -> println("    " + (line.length() <= MAX_LINE_LENGTH
              ? line : line.substring(0, MAX_LINE_LENGTH - 1) + "…")));
    }
    return ExitCode.OK;
  }

  /**
   * {@code kb export}: writes a collection to a file for another system.
   *
   * @param name collection name
   * @param file file or directory to write to
   * @param format file format
   * @param noVectors whether to leave the vectors out
   * @return exit code
   */
  @Command(name = "export", mixinStandardHelpOptions = true,
      description = "Export a collection with the text of its documents.")
  public int export(
      @Parameters(index = "0", paramLabel = "NAME", description = "Collection name.") String name,
      @Parameters(index = "1", arity = "0..1", defaultValue = "", paramLabel = "FILE",
          description = "File or directory, defaults to a file named after the collection.")
      String file,
      @Option(names = "--format", defaultValue = "bundle", paramLabel = "FORMAT",
          converter = KnowledgeExportFormatConverter.class,
          description = "bundle (default, can be imported back) or jsonl.")
      KnowledgeExportFormat format,
      @Option(names = "--no-vectors", description = "Export only the text and its metadata.")
      boolean noVectors) {
    println("⚠ Файл выгрузки содержит текст документов коллекции");
    ExportedCollectionResult result = exportCollectionUseCase.execute(
        mapper.toExportCommand(name, directory(), file, format, !noVectors));
    println("Коллекция " + result.collection() + " выгружена в " + result.file()
        + ": фрагментов — " + result.chunks() + (result.vectors() ? "" : ", без векторов"));
    return ExitCode.OK;
  }

  /**
   * {@code kb import}: creates a collection from an exported bundle; Ctrl+C stops it.
   *
   * @param file bundle file
   * @return exit code, a failure if the import was stopped
   */
  @Command(name = "import", mixinStandardHelpOptions = true,
      description = "Create a collection from an exported bundle.")
  public int importBundle(
      @Parameters(paramLabel = "FILE", description = "Bundle file.") String file) {
    Thread importing = Thread.currentThread();
    AtomicBoolean cancelled = new AtomicBoolean();
    Terminal.SignalHandler previous = terminal.handle(Terminal.Signal.INT, signal -> {
      cancelled.set(true);
      importing.interrupt();
    });
    ImportedCollectionResult result;
    try {
      result = importCollectionUseCase.execute(mapper.toImportCommand(directory(), file));
    } catch (RuntimeException e) {
      if (!cancelled.get()) {
        throw e;
      }
      result = null;
    } finally {
      terminal.handle(Terminal.Signal.INT, previous);
      // The interruption is spent on the import, the REPL goes on reading.
      Thread.interrupted();
      clearStatusLine();
    }
    if (result == null) {
      println("⏹ Загрузка остановлена, коллекция не создана");
      return ExitCode.SOFTWARE;
    }
    println("Загружена коллекция " + result.collection() + ": документов — "
        + result.documents() + ", фрагментов — " + result.chunks()
        + (result.reembedded() ? ", векторы посчитаны заново активной моделью" : ""));
    return ExitCode.OK;
  }

  /**
   * {@code kb remove}: deletes a collection with its index after asking on an interactive
   * terminal; the documents themselves stay.
   *
   * @param name collection name
   * @param confirmed whether to skip the question
   * @return exit code
   */
  @Command(name = "remove", mixinStandardHelpOptions = true,
      description = "Delete a collection and its index; the documents stay.")
  public int remove(
      @Parameters(paramLabel = "NAME", description = "Collection name.") String name,
      @Option(names = {"-y", "--yes"}, description = "Do not ask for confirmation.")
      boolean confirmed) {
    if (!confirmed && prompt.interactive() && !YES.contains(prompt.ask(
        "Удалить коллекцию " + name + " и её индекс? [y/N] ").toLowerCase(Locale.ROOT))) {
      println("Отменено");
      return ExitCode.OK;
    }
    KnowledgeCollectionResult deleted =
        deleteCollectionUseCase.execute(mapper.toDeleteCommand(name, directory()));
    println("Коллекция " + deleted.name() + " удалена, сами документы не тронуты");
    return ExitCode.OK;
  }

  private Path directory() {
    return (workingDirectory == null ? Path.of("") : workingDirectory)
        .toAbsolutePath().normalize();
  }

  private static String scope(KnowledgeScope scope) {
    return scope == KnowledgeScope.GLOBAL ? "общая" : "проекта";
  }

  /** Wipes what an unfinished progress left; the cursor is at the start of its line. */
  private void clearStatusLine() {
    terminal.puts(Capability.clr_eol);
    terminal.flush();
  }

  private void println(String text) {
    terminal.writer().println(text);
    terminal.writer().flush();
  }
}
