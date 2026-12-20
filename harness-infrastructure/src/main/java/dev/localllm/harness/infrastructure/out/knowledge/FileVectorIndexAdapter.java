package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.fasterxml.uuid.Generators;
import com.fasterxml.uuid.impl.TimeBasedEpochGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.SearchHit;
import dev.localllm.harness.application.port.out.VectorIndexPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.knowledge.dto.JsonlChunkLine;
import dev.localllm.harness.infrastructure.out.knowledge.dto.JsonlFileLine;
import dev.localllm.harness.infrastructure.out.knowledge.mapper.KnowledgeFileMapper;

/**
 * Vector index of a collection in {@code <HARNESS_HOME>/knowledge/<id>/}, searched by brute
 * force (ADR-012, section 2).
 *
 * <ul>
 *   <li>{@code vectors.f32}: normalized little-endian float32 vectors, the row is the ordinal
 *       of a chunk; searched through a memory map.
 *   <li>{@code chunks.jsonl}: the chunks, appended; the last line of an ordinal wins.
 *   <li>{@code files.jsonl}: documents with their hash and ordinals, or tombstones; the last
 *       line of a path wins. It is written last, so a chunk is alive only once its document
 *       line lists it, and a write cut short leaves only unreachable rows.
 * </ul>
 *
 * <p>When dead rows outnumber the live ones, the three files are rewritten with the live rows
 * in their old order. The new files are moved in place after a {@code compact.done} marker is
 * created, and the next access finishes the moves if the process died between them. Every
 * access holds a lock on {@code .lock}, so the CLI and {@code harness serve} can share an index.
 */
@Component
public class FileVectorIndexAdapter implements VectorIndexPort {

  /** Fewest rows before an index is compacted; small indexes are left alone. */
  static final int COMPACT_MIN_ROWS = 32;

  private static final Logger log = LoggerFactory.getLogger(FileVectorIndexAdapter.class);
  private static final String VECTORS = "vectors.f32";
  private static final String CHUNKS = "chunks.jsonl";
  private static final String FILES = "files.jsonl";
  private static final String COMPACTED = ".compact";
  private static final String COMPACT_DONE = "compact.done";
  // One monitor per folder for the whole JVM: a second FileLock from the same JVM would throw.
  private static final TimeBasedEpochGenerator CHUNK_IDS = Generators.timeBasedEpochGenerator();
  private static final ConcurrentMap<Path, Object> MONITORS = new ConcurrentHashMap<>();

  private final Path root;
  private final JsonMapper jsonMapper;
  private final KnowledgeFileMapper fileMapper;

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the knowledge directory
   * @param jsonMapper mapper of the JSONL files
   * @param fileMapper converts chunks and lines
   */
  public FileVectorIndexAdapter(HarnessProperties properties,
      @Qualifier("jsonlMapper") JsonMapper jsonMapper, KnowledgeFileMapper fileMapper) {
    this.root = properties.knowledgeDirectory().toAbsolutePath().normalize();
    this.jsonMapper = jsonMapper;
    this.fileMapper = fileMapper;
  }

  @Override
  public Map<String, String> documents(KnowledgeCollectionId collection) {
    Path folder = folder(collection);
    return locked(folder, () -> {
      Map<String, String> documents = new LinkedHashMap<>();
      readFiles(folder).forEach((path, line) -> documents.put(path, line.sha256()));
      return documents;
    });
  }

  @Override
  public long sizeBytes(KnowledgeCollectionId collection) {
    Path folder = folder(collection);
    return locked(folder, () -> {
      long size = 0;
      try (Stream<Path> files = Files.list(folder)) {
        for (Path file : files.toList()) {
          size += Files.size(file);
        }
      } catch (IOException e) {
        throw new UncheckedIOException("Cannot read " + folder + ": " + e.getMessage(), e);
      }
      return size;
    });
  }

  @Override
  public void put(KnowledgeCollectionId collection, String path, String sha256,
      List<KnowledgeChunk> chunks, List<float[]> vectors) {
    if (chunks.size() != vectors.size()) {
      throw new IllegalArgumentException(
          chunks.size() + " chunks but " + vectors.size() + " vectors");
    }
    Path folder = folder(collection);
    locked(folder, () -> {
      int dimensions = vectors.isEmpty() ? 0 : vectors.getFirst().length;
      int first = vectors.isEmpty() ? 0 : appendVectors(folder, vectors, dimensions);
      List<JsonlChunkLine> lines = new ArrayList<>(chunks.size());
      List<Integer> ordinals = new ArrayList<>(chunks.size());
      for (int i = 0; i < chunks.size(); i++) {
        String id = CHUNK_IDS.generate().toString();
        lines.add(fileMapper.toLine(chunks.get(i), id, first + i));
        ordinals.add(first + i);
      }
      append(folder.resolve(CHUNKS), lines);
      append(folder.resolve(FILES), List.of(fileMapper.toFileLine(path, sha256, ordinals)));
      if (dimensions > 0) {
        compactIfOutdated(folder, dimensions);
      }
      return null;
    });
  }

  @Override
  public void remove(KnowledgeCollectionId collection, String path) {
    Path folder = folder(collection);
    locked(folder, () -> {
      if (readFiles(folder).containsKey(path)) {
        append(folder.resolve(FILES), List.of(fileMapper.toTombstone(path)));
      }
      return null;
    });
  }

  @Override
  public List<SearchHit> search(KnowledgeCollectionId collection, float[] query, int limit) {
    Path folder = folder(collection);
    return locked(folder, () -> {
      Set<Integer> live = liveOrdinals(readFiles(folder));
      if (live.isEmpty() || limit <= 0 || !Files.isRegularFile(folder.resolve(VECTORS))) {
        return List.of();
      }
      PriorityQueue<Scored> top = closest(map(folder.resolve(VECTORS)), live, query, limit);
      Map<Integer, JsonlChunkLine> chunks = readChunks(folder,
          new HashSet<>(top.stream().map(Scored::ordinal).toList()));
      List<SearchHit> hits = new ArrayList<>(top.size());
      for (Scored scored : top) {
        JsonlChunkLine line = chunks.get(scored.ordinal());
        if (line != null) {
          hits.add(new SearchHit(collection, fileMapper.toChunk(line), scored.score()));
        }
      }
      hits.sort(Comparator.comparingDouble(SearchHit::score).reversed());
      return hits;
    });
  }

  // shortcut: the whole collection goes to the heap (about 100 MB at 20k chunks of 1024
  // dimensions); stream the chunks if exports of much larger collections are needed.
  @Override
  public List<IndexedChunk> chunks(KnowledgeCollectionId collection, int dimensions) {
    Path folder = folder(collection);
    return locked(folder, () -> {
      Map<Integer, String> hashes = new TreeMap<>();
      for (JsonlFileLine line : readFiles(folder).values()) {
        // readFiles keeps only lines that have both.
        String sha256 = Objects.requireNonNull(line.sha256());
        Objects.requireNonNull(line.ordinals())
            .forEach(ordinal -> hashes.put(ordinal, sha256));
      }
      if (hashes.isEmpty() || !Files.isRegularFile(folder.resolve(VECTORS))) {
        return List.of();
      }
      FloatBuffer vectors = map(folder.resolve(VECTORS));
      int rows = vectors.capacity() / dimensions;
      Map<Integer, JsonlChunkLine> lines = readChunks(folder, hashes.keySet());
      List<IndexedChunk> chunks = new ArrayList<>(hashes.size());
      hashes.forEach((ordinal, sha256) -> {
        JsonlChunkLine line = lines.get(ordinal);
        if (line != null && ordinal < rows) {
          float[] vector = new float[dimensions];
          vectors.get(ordinal * dimensions, vector);
          chunks.add(new IndexedChunk(line.id(), sha256, fileMapper.toChunk(line), vector));
        }
      });
      return chunks;
    });
  }

  @Override
  public void drop(KnowledgeCollectionId collection) {
    Path folder = folder(collection);
    if (!Files.isDirectory(folder)) {
      return;
    }
    locked(folder, () -> {
      try (Stream<Path> paths = Files.walk(folder)) {
        for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
          Files.deleteIfExists(path);
        }
      } catch (IOException e) {
        throw new UncheckedIOException("Cannot delete " + folder + ": " + e.getMessage(), e);
      }
      return null;
    });
  }

  private Path folder(KnowledgeCollectionId collection) {
    return root.resolve(collection.toString());
  }

  /** Appends vectors after the last whole row, dropping a row cut short by a crash. */
  private static int appendVectors(Path folder, List<float[]> vectors, int dimensions) {
    long rowBytes = 4L * dimensions;
    ByteBuffer buffer = ByteBuffer.allocate(Math.toIntExact(rowBytes * vectors.size()))
        .order(ByteOrder.LITTLE_ENDIAN);
    for (float[] vector : vectors) {
      if (vector.length != dimensions) {
        throw new IllegalArgumentException(
            "vector of " + vector.length + " dimensions, expected " + dimensions);
      }
      buffer.asFloatBuffer().put(vector);
      buffer.position(buffer.position() + vector.length * Float.BYTES);
    }
    buffer.flip();
    try (FileChannel channel = FileChannel.open(folder.resolve(VECTORS),
        StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
      long rows = channel.size() / rowBytes;
      channel.truncate(rows * rowBytes);
      channel.position(rows * rowBytes);
      while (buffer.hasRemaining()) {
        channel.write(buffer);
      }
      return Math.toIntExact(rows);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + folder.resolve(VECTORS) + ": "
          + e.getMessage(), e);
    }
  }

  // shortcut: the map is released by the GC, so on Windows a compaction right after a search
  // may fail to replace vectors.f32; read the rows into a buffer if Windows is supported.
  private static FloatBuffer map(Path file) {
    try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ)) {
      return channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
          .order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file + ": " + e.getMessage(), e);
    }
  }

  /** Keeps the {@code limit} rows closest to the query; rows past the file end are skipped. */
  private static PriorityQueue<Scored> closest(FloatBuffer vectors, Set<Integer> live,
      float[] query, int limit) {
    PriorityQueue<Scored> top = new PriorityQueue<>(Comparator.comparingDouble(Scored::score));
    int rows = vectors.capacity() / query.length;
    for (int ordinal : live) {
      if (ordinal < rows) {
        top.add(new Scored(ordinal, dot(vectors, ordinal * query.length, query)));
        if (top.size() > limit) {
          top.poll();
        }
      }
    }
    return top;
  }

  private static double dot(FloatBuffer vectors, int offset, float[] query) {
    double sum = 0;
    for (int i = 0; i < query.length; i++) {
      sum += vectors.get(offset + i) * query[i];
    }
    return sum;
  }

  private static Set<Integer> liveOrdinals(Map<String, JsonlFileLine> files) {
    Set<Integer> live = new HashSet<>();
    for (JsonlFileLine line : files.values()) {
      if (line.ordinals() != null) {
        live.addAll(line.ordinals());
      }
    }
    return live;
  }

  private void compactIfOutdated(Path folder, int dimensions) {
    Map<String, JsonlFileLine> files = readFiles(folder);
    List<Integer> live = new ArrayList<>(liveOrdinals(files));
    long rowBytes = 4L * dimensions;
    long rows;
    try {
      rows = Files.size(folder.resolve(VECTORS)) / rowBytes;
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + folder.resolve(VECTORS), e);
    }
    if (rows < COMPACT_MIN_ROWS || rows <= 2L * live.size()) {
      return;
    }
    live.sort(null);
    try {
      writeVectors(folder, live, dimensions);
      rewriteLines(folder, files, live);
      Files.createFile(folder.resolve(COMPACT_DONE));
      finishCompaction(folder);
      log.info("Compacted {}: {} rows, {} alive", folder, rows, live.size());
    } catch (IOException e) {
      log.warn("Cannot compact {}: {}", folder, e.getMessage());
    }
  }

  /** Writes the compacted chunks and documents, live rows renumbered in their old order. */
  private void rewriteLines(Path folder, Map<String, JsonlFileLine> files, List<Integer> live)
      throws IOException {
    Map<Integer, Integer> renumbered = new HashMap<>();
    for (int ordinal : live) {
      renumbered.put(ordinal, renumbered.size());
    }
    Map<Integer, JsonlChunkLine> chunks = readChunks(folder, new HashSet<>(live));
    List<JsonlChunkLine> chunkLines = new ArrayList<>(chunks.size());
    for (int row = 0; row < live.size(); row++) {
      JsonlChunkLine line = chunks.get(live.get(row));
      if (line != null) {
        chunkLines.add(new JsonlChunkLine(line.id(), row, line.source(),
            line.text(), line.startLine(), line.endLine(), line.title()));
      }
    }
    write(folder.resolve(CHUNKS + COMPACTED), chunkLines);
    List<JsonlFileLine> fileLines = new ArrayList<>(files.size());
    for (JsonlFileLine line : files.values()) {
      fileLines.add(new JsonlFileLine(line.path(), line.sha256(),
          line.ordinals() == null ? null
              : line.ordinals().stream().map(renumbered::get).toList(),
          null));
    }
    write(folder.resolve(FILES + COMPACTED), fileLines);
  }

  private static void writeVectors(Path folder, List<Integer> live, int dimensions)
      throws IOException {
    int rowBytes = 4 * dimensions;
    try (FileChannel source = FileChannel.open(folder.resolve(VECTORS), StandardOpenOption.READ);
        FileChannel target = FileChannel.open(folder.resolve(VECTORS + COMPACTED),
            StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
            StandardOpenOption.WRITE)) {
      for (int ordinal : live) {
        source.transferTo((long) ordinal * rowBytes, rowBytes, target);
      }
    }
  }

  /** Moves compacted files in place once the marker says they are complete; else drops them. */
  private static void recover(Path folder) throws IOException {
    if (Files.exists(folder.resolve(COMPACT_DONE))) {
      finishCompaction(folder);
      return;
    }
    for (String name : List.of(VECTORS, CHUNKS, FILES)) {
      Files.deleteIfExists(folder.resolve(name + COMPACTED));
    }
  }

  private static void finishCompaction(Path folder) throws IOException {
    for (String name : List.of(VECTORS, CHUNKS, FILES)) {
      Path compacted = folder.resolve(name + COMPACTED);
      if (Files.exists(compacted)) {
        Files.move(compacted, folder.resolve(name),
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      }
    }
    Files.delete(folder.resolve(COMPACT_DONE));
  }

  private Map<String, JsonlFileLine> readFiles(Path folder) {
    Map<String, JsonlFileLine> files = new LinkedHashMap<>();
    for (JsonlFileLine line : readLines(folder.resolve(FILES), JsonlFileLine.class)) {
      if (Boolean.TRUE.equals(line.deleted())) {
        files.remove(line.path());
      } else if (line.sha256() == null || line.ordinals() == null) {
        log.warn("Skipping incomplete document {} in {}", line.path(), folder);
      } else {
        files.remove(line.path());
        files.put(line.path(), line);
      }
    }
    return files;
  }

  private Map<Integer, JsonlChunkLine> readChunks(Path folder, Set<Integer> wanted) {
    Map<Integer, JsonlChunkLine> chunks = new HashMap<>();
    // shortcut: parses the whole chunks.jsonl per search (tens of ms at 20k chunks); keep line
    // offsets in files.jsonl if searches get slow.
    for (JsonlChunkLine line : readLines(folder.resolve(CHUNKS), JsonlChunkLine.class)) {
      if (wanted.contains(line.ordinal())) {
        chunks.put(line.ordinal(), line);
      }
    }
    return chunks;
  }

  private <T> List<T> readLines(Path file, Class<T> type) {
    if (!Files.isRegularFile(file)) {
      return List.of();
    }
    List<String> raw;
    try {
      raw = Files.readAllLines(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file + ": " + e.getMessage(), e);
    }
    List<T> parsed = new ArrayList<>(raw.size());
    for (int i = 0; i < raw.size(); i++) {
      String text = raw.get(i);
      if (text.isBlank()) {
        continue;
      }
      try {
        parsed.add(jsonMapper.readValue(text, type));
      } catch (JacksonException e) {
        log.warn("Skipping corrupted line {} of {}: {}", i + 1, file, e.getOriginalMessage());
      }
    }
    return parsed;
  }

  private void append(Path file, List<?> lines) {
    try {
      Files.writeString(file, serialize(lines), StandardCharsets.UTF_8,
          StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + file + ": " + e.getMessage(), e);
    }
  }

  private void write(Path file, List<?> lines) throws IOException {
    Files.writeString(file, serialize(lines), StandardCharsets.UTF_8);
  }

  private String serialize(List<?> lines) {
    StringBuilder text = new StringBuilder();
    for (Object line : lines) {
      text.append(jsonMapper.writeValueAsString(line)).append('\n');
    }
    return text.toString();
  }

  private static <T> T locked(Path folder, Supplier<T> action) {
    synchronized (MONITORS.computeIfAbsent(folder, key -> new Object())) {
      try {
        Files.createDirectories(folder);
        try (FileChannel channel = FileChannel.open(folder.resolve(".lock"),
            StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
          FileLock lock = channel.lock();
          try {
            recover(folder);
            return action.get();
          } finally {
            lock.release();
          }
        }
      } catch (IOException e) {
        throw new UncheckedIOException("Cannot lock " + folder + ": " + e.getMessage(), e);
      }
    }
  }

  private record Scored(int ordinal, double score) {
  }
}
