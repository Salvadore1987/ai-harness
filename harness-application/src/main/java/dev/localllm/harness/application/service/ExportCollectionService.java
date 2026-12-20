package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import dev.localllm.harness.application.dto.command.ExportCollectionCommand;
import dev.localllm.harness.application.dto.result.ExportedCollectionResult;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeBundle;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.port.in.ExportCollectionUseCase;
import dev.localllm.harness.application.port.out.AnswerFilePort;
import dev.localllm.harness.application.port.out.KnowledgeBundlePort;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Exports a collection with the absolute paths of its documents replaced by short source names,
 * so the folders of the user stay private.
 */
public class ExportCollectionService implements ExportCollectionUseCase {

  private final KnowledgeCatalog knowledgeCatalog;
  private final VectorIndexPort vectorIndexPort;
  private final KnowledgeIndexer indexer;
  private final KnowledgeBundlePort bundlePort;
  private final AnswerFilePort answerFilePort;
  private final Clock clock;
  private final KnowledgeApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param knowledgeCatalog finds the collection
   * @param vectorIndexPort reads its chunks
   * @param indexer refuses a collection being indexed
   * @param bundlePort writes the file
   * @param answerFilePort tells directories from files
   * @param clock time of the export
   * @param mapper builds the result
   */
  public ExportCollectionService(KnowledgeCatalog knowledgeCatalog,
      VectorIndexPort vectorIndexPort, KnowledgeIndexer indexer, KnowledgeBundlePort bundlePort,
      AnswerFilePort answerFilePort, Clock clock, KnowledgeApplicationMapper mapper) {
    this.knowledgeCatalog = knowledgeCatalog;
    this.vectorIndexPort = vectorIndexPort;
    this.indexer = indexer;
    this.bundlePort = bundlePort;
    this.answerFilePort = answerFilePort;
    this.clock = clock;
    this.mapper = mapper;
  }

  @Override
  public ExportedCollectionResult execute(ExportCollectionCommand command) {
    KnowledgeCollection collection =
        knowledgeCatalog.resolve(command.name(), command.workingDirectory());
    indexer.requireIdle(collection);
    Map<KnowledgeSource, String> names = names(collection.sources());
    List<KnowledgeSource> sources = names.entrySet().stream()
        .map(entry -> new KnowledgeSource(entry.getKey().kind(), entry.getValue()))
        .toList();
    List<IndexedChunk> chunks = new ArrayList<>();
    for (IndexedChunk indexed
        : vectorIndexPort.chunks(collection.id(), collection.embedding().dimensions())) {
      KnowledgeChunk chunk = indexed.chunk();
      // A document of no source is a leftover the next indexing removes.
      names.entrySet().stream()
          .filter(source -> KnowledgeIndexer.belongsTo(chunk.source(), source.getKey()))
          .findFirst()
          .ifPresent(source -> chunks.add(new IndexedChunk(indexed.id(), indexed.sha256(),
              new KnowledgeChunk(relative(chunk.source(), source.getKey(), source.getValue()),
                  chunk.text(), chunk.startLine(), chunk.endLine(), chunk.title()),
              command.vectors() ? indexed.vector() : null)));
    }
    Path file = target(command, collection.name() + command.format().extension());
    bundlePort.write(file, new KnowledgeBundle(collection.name(), collection.scope(), sources,
        collection.embedding(), collection.chunking(), clock.instant(), chunks),
        command.format());
    return mapper.toExportedCollectionResult(
        collection.name(), file, chunks.size(), command.vectors());
  }

  private Path target(ExportCollectionCommand command, String generatedName) {
    Path requested = command.workingDirectory().resolve(command.path().strip())
        .toAbsolutePath().normalize();
    return command.path().isBlank() || answerFilePort.isDirectory(requested)
        ? requested.resolve(generatedName) : requested;
  }

  /** Names each source by the last part of its path; a repeated name gets a number. */
  private static Map<KnowledgeSource, String> names(List<KnowledgeSource> sources) {
    Map<KnowledgeSource, String> names = new LinkedHashMap<>();
    Set<String> used = new HashSet<>();
    for (KnowledgeSource source : sources) {
      String base = switch (source.kind()) {
        case FOLDER, FILE ->
            Objects.toString(Path.of(source.location()).getFileName(), "root");
        case SESSION, IMPORTED -> source.location();
      };
      String name = base;
      for (int number = 2; !used.add(name); number++) {
        name = number + "-" + base;
      }
      names.put(source, name);
    }
    return names;
  }

  private static String relative(String key, KnowledgeSource source, String name) {
    return switch (source.kind()) {
      case FOLDER -> name + "/" + Path.of(source.location()).relativize(Path.of(key));
      case FILE, SESSION -> name;
      case IMPORTED -> name + key.substring(source.location().length());
    };
  }
}
