package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.exception.IndexingInProgressException;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.KnowledgeSourceKind;
import dev.localllm.harness.application.model.SourceDocument;
import dev.localllm.harness.application.port.out.DocumentSourcePort;
import dev.localllm.harness.application.port.out.EmbeddingPort;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.application.port.out.TurnOutputPort;
import dev.localllm.harness.application.port.out.VectorIndexPort;

/**
 * Brings the index of a collection in line with its sources, one indexing per collection.
 *
 * <p>Only documents whose SHA-256 changed are read and embedded; documents that left the sources
 * leave the index. A collection made with another embedding model is indexed anew with the
 * active one. While a turn runs, the indexing waits between documents, so the model server
 * serves the turn first. A cancelled indexing stops after the current document.
 *
 * <p>A document is keyed in the index by its absolute path, or by the session id. Documents of
 * an imported bundle are keyed by their path in it; they have no file to read again, so an
 * indexing keeps them, and a change of the embedding model embeds their text from the index.
 */
public class KnowledgeIndexer {

  private static final Duration TURN_POLL = Duration.ofMillis(250);

  private final KnowledgeCatalogPort catalogPort;
  private final VectorIndexPort vectorIndexPort;
  private final DocumentSourcePort documentSourcePort;
  private final EmbeddingPort embeddingPort;
  private final TextChunker chunker;
  private final TurnCancellation turns;
  private final TurnOutputPort turnOutputPort;
  private final KnowledgeApplicationMapper mapper;
  private final Map<KnowledgeCollectionId, AtomicBoolean> running = new ConcurrentHashMap<>();

  /**
   * Creates the indexer.
   *
   * @param catalogPort stores a collection whose embedding model changed
   * @param vectorIndexPort the index
   * @param documentSourcePort lists and reads the documents
   * @param embeddingPort the active embedding model
   * @param chunker cuts documents into chunks
   * @param turns tells whether a turn runs
   * @param turnOutputPort receives the progress
   * @param mapper builds the progress and the result
   */
  public KnowledgeIndexer(KnowledgeCatalogPort catalogPort, VectorIndexPort vectorIndexPort,
      DocumentSourcePort documentSourcePort, EmbeddingPort embeddingPort, TextChunker chunker,
      TurnCancellation turns, TurnOutputPort turnOutputPort, KnowledgeApplicationMapper mapper) {
    this.catalogPort = catalogPort;
    this.vectorIndexPort = vectorIndexPort;
    this.documentSourcePort = documentSourcePort;
    this.embeddingPort = embeddingPort;
    this.chunker = chunker;
    this.turns = turns;
    this.turnOutputPort = turnOutputPort;
    this.mapper = mapper;
  }

  /**
   * Indexes a collection; blocks until it is done or cancelled.
   *
   * @param collection the collection
   * @return what was indexed
   * @throws IndexingInProgressException if the collection is already being indexed
   */
  public IndexingResult index(KnowledgeCollection collection) {
    AtomicBoolean cancelled = new AtomicBoolean();
    if (running.putIfAbsent(collection.id(), cancelled) != null) {
      throw new IndexingInProgressException(collection.name());
    }
    try {
      return run(collection, cancelled);
    } finally {
      running.remove(collection.id());
    }
  }

  /**
   * Tells whether a collection is being indexed.
   *
   * @param id the collection
   * @return {@code true} during its indexing
   */
  public boolean isIndexing(KnowledgeCollectionId id) {
    return running.containsKey(id);
  }

  /**
   * Refuses a change that must not run during the indexing of a collection.
   *
   * @param collection the collection
   * @throws IndexingInProgressException if it is being indexed
   */
  public void requireIdle(KnowledgeCollection collection) {
    if (isIndexing(collection.id())) {
      throw new IndexingInProgressException(collection.name());
    }
  }

  /**
   * Asks the indexing of a collection to stop after the current document.
   *
   * @param id the collection
   * @return {@code true} if it was being indexed
   */
  public boolean cancel(KnowledgeCollectionId id) {
    AtomicBoolean cancelled = running.get(id);
    if (cancelled == null) {
      return false;
    }
    cancelled.set(true);
    return true;
  }

  /**
   * Removes the documents of sources a collection no longer has.
   *
   * @param collection the collection
   * @param removed sources taken away from it
   */
  public void forget(KnowledgeCollection collection, List<KnowledgeSource> removed) {
    if (removed.isEmpty()) {
      return;
    }
    for (String key : vectorIndexPort.documents(collection.id()).keySet()) {
      if (removed.stream().anyMatch(source -> belongsTo(key, source))) {
        vectorIndexPort.remove(collection.id(), key);
      }
    }
  }

  /**
   * Makes new vectors for chunks with the active model, waiting while a turn runs.
   *
   * @param collection collection the progress is reported for
   * @param chunks chunks to embed
   * @return the chunks with their new vectors, grouped by document
   * @throws CancellationException if the thread is interrupted
   */
  public List<IndexedChunk> embed(KnowledgeCollection collection, List<IndexedChunk> chunks) {
    return embed(collection, chunks, new AtomicBoolean());
  }

  /**
   * Puts chunks that have vectors into an index.
   *
   * @param id the collection
   * @param chunks chunks of whole documents
   */
  public void store(KnowledgeCollectionId id, List<IndexedChunk> chunks) {
    byDocument(chunks).forEach((key, document) -> vectorIndexPort.put(id, key,
        document.getFirst().sha256(), document.stream().map(IndexedChunk::chunk).toList(),
        document.stream().map(chunk -> Objects.requireNonNull(chunk.vector())).toList()));
  }

  private List<IndexedChunk> embed(KnowledgeCollection collection, List<IndexedChunk> chunks,
      AtomicBoolean cancelled) {
    Map<String, List<IndexedChunk>> documents = byDocument(chunks);
    List<IndexedChunk> embedded = new ArrayList<>(chunks.size());
    int done = 0;
    for (List<IndexedChunk> document : documents.values()) {
      if (!awaitNoTurn(cancelled)) {
        throw new CancellationException("Embedding of " + collection.name() + " is cancelled");
      }
      List<float[]> vectors = embeddingPort.embedDocuments(
          document.stream().map(chunk -> chunk.chunk().text()).toList());
      for (int i = 0; i < document.size(); i++) {
        IndexedChunk chunk = document.get(i);
        embedded.add(
            new IndexedChunk(chunk.id(), chunk.sha256(), chunk.chunk(), vectors.get(i)));
      }
      done++;
      turnOutputPort.onKnowledgeProgress(
          mapper.toProgressResult(collection, done, documents.size()));
    }
    return embedded;
  }

  private static Map<String, List<IndexedChunk>> byDocument(List<IndexedChunk> chunks) {
    return chunks.stream().collect(Collectors.groupingBy(
        chunk -> chunk.chunk().source(), LinkedHashMap::new, Collectors.toList()));
  }

  private IndexingResult run(KnowledgeCollection collection, AtomicBoolean cancelled) {
    KnowledgeCollection target;
    try {
      target = withActiveModel(collection, cancelled);
    } catch (CancellationException e) {
      return mapper.toIndexingResult(collection.name(), 0, 0, 0, 0, true);
    }
    KnowledgeCollectionId id = target.id();
    Map<String, String> indexed = new HashMap<>(vectorIndexPort.documents(id));
    Map<String, Pending> current = new LinkedHashMap<>();
    for (KnowledgeSource source : target.sources()) {
      for (SourceDocument document : documentSourcePort.documents(source)) {
        current.putIfAbsent(key(source, document), new Pending(source, document));
      }
    }
    // Last, so a file or session that is also a source of its own is read again.
    for (KnowledgeSource source : imported(target)) {
      indexed.forEach((key, sha256) -> {
        if (belongsTo(key, source)) {
          current.putIfAbsent(key, new Pending(source, new SourceDocument(key, sha256)));
        }
      });
    }
    int removed = 0;
    for (String key : indexed.keySet()) {
      if (!current.containsKey(key)) {
        vectorIndexPort.remove(id, key);
        removed++;
      }
    }
    List<Map.Entry<String, Pending>> changed = current.entrySet().stream()
        .filter(entry -> !entry.getValue().document().sha256().equals(indexed.get(entry.getKey())))
        .toList();
    int unchanged = current.size() - changed.size();
    int done = 0;
    int chunks = 0;
    boolean stopped = false;
    turnOutputPort.onKnowledgeProgress(mapper.toProgressResult(target, 0, changed.size()));
    for (Map.Entry<String, Pending> entry : changed) {
      if (!awaitNoTurn(cancelled)) {
        stopped = true;
        break;
      }
      chunks += embed(target, entry.getKey(), entry.getValue());
      done++;
      turnOutputPort.onKnowledgeProgress(mapper.toProgressResult(target, done, changed.size()));
    }
    return mapper.toIndexingResult(target.name(), done, removed, unchanged, chunks, stopped);
  }

  private int embed(KnowledgeCollection collection, String key, Pending pending) {
    String text = documentSourcePort.read(pending.source(), pending.document().path());
    List<KnowledgeChunk> chunks = chunker.chunk(key, text, collection.chunking());
    List<float[]> vectors = chunks.isEmpty() ? List.of()
        : embeddingPort.embedDocuments(chunks.stream().map(KnowledgeChunk::text).toList());
    vectorIndexPort.put(collection.id(), key, pending.document().sha256(), chunks, vectors);
    return chunks.size();
  }

  /** A collection made with another model is dropped and indexed again with the active one. */
  private KnowledgeCollection withActiveModel(KnowledgeCollection collection,
      AtomicBoolean cancelled) {
    EmbeddingProfile active = embeddingPort.profile();
    if (active.equals(collection.embedding())) {
      return collection;
    }
    List<KnowledgeSource> imported = imported(collection);
    // Embedded before the drop: the index holds the only copy of the imported text.
    List<IndexedChunk> kept = imported.isEmpty() ? List.of() : embed(collection,
        vectorIndexPort.chunks(collection.id(), collection.embedding().dimensions()).stream()
            .filter(chunk -> imported.stream()
                .anyMatch(source -> belongsTo(chunk.chunk().source(), source)))
            .toList(),
        cancelled);
    vectorIndexPort.drop(collection.id());
    KnowledgeCollection updated = new KnowledgeCollection(collection.id(), collection.name(),
        collection.scope(), collection.project(), collection.sources(), active,
        collection.chunking(), collection.enabled());
    catalogPort.save(updated);
    store(updated.id(), kept);
    return updated;
  }

  private static List<KnowledgeSource> imported(KnowledgeCollection collection) {
    return collection.sources().stream()
        .filter(source -> source.kind() == KnowledgeSourceKind.IMPORTED)
        .toList();
  }

  /** Waits while a turn runs; {@code false} once the indexing is cancelled. */
  private boolean awaitNoTurn(AtomicBoolean cancelled) {
    try {
      while (turns.isTurnRunning() && !cancelled.get()) {
        Thread.sleep(TURN_POLL);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
    return !cancelled.get();
  }

  private static String key(KnowledgeSource source, SourceDocument document) {
    return source.kind() == KnowledgeSourceKind.FOLDER
        ? Path.of(source.location()).resolve(document.path()).toString()
        : source.location();
  }

  /**
   * Tells whether a document comes from a source.
   *
   * @param key key of the document in the index
   * @param source the source
   * @return {@code true} if it does
   */
  static boolean belongsTo(String key, KnowledgeSource source) {
    return switch (source.kind()) {
      case FOLDER -> Path.of(key).startsWith(Path.of(source.location()));
      case FILE, SESSION -> key.equals(source.location());
      case IMPORTED -> key.equals(source.location()) || key.startsWith(source.location() + "/");
    };
  }

  private record Pending(KnowledgeSource source, SourceDocument document) {
  }
}
