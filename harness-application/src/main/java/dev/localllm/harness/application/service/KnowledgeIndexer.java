package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import dev.localllm.harness.application.dto.result.IndexingResult;
import dev.localllm.harness.application.exception.IndexingInProgressException;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.model.EmbeddingProfile;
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
 * <p>A document is keyed in the index by its absolute path, or by the session id.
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

  private IndexingResult run(KnowledgeCollection collection, AtomicBoolean cancelled) {
    KnowledgeCollection target = withActiveModel(collection);
    KnowledgeCollectionId id = target.id();
    Map<String, String> indexed = new HashMap<>(vectorIndexPort.documents(id));
    Map<String, Pending> current = new LinkedHashMap<>();
    for (KnowledgeSource source : target.sources()) {
      for (SourceDocument document : documentSourcePort.documents(source)) {
        current.putIfAbsent(key(source, document), new Pending(source, document));
      }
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
  private KnowledgeCollection withActiveModel(KnowledgeCollection collection) {
    EmbeddingProfile active = embeddingPort.profile();
    if (active.equals(collection.embedding())) {
      return collection;
    }
    vectorIndexPort.drop(collection.id());
    KnowledgeCollection updated = new KnowledgeCollection(collection.id(), collection.name(),
        collection.scope(), collection.project(), collection.sources(), active,
        collection.chunking(), collection.enabled());
    catalogPort.save(updated);
    return updated;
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

  private static boolean belongsTo(String key, KnowledgeSource source) {
    return source.kind() == KnowledgeSourceKind.FOLDER
        ? Path.of(key).startsWith(Path.of(source.location()))
        : key.equals(source.location());
  }

  private record Pending(KnowledgeSource source, SourceDocument document) {
  }
}
