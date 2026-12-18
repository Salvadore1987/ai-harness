package dev.localllm.harness.infrastructure.out.memory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.port.out.MemoryPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.memory.dto.JsonlMemoryLine;
import dev.localllm.harness.infrastructure.out.memory.mapper.JsonlMemoryLineMapper;

/**
 * Long-term memory in {@code <HARNESS_HOME>/memory.jsonl}.
 *
 * <p>A change appends a line: the entry as it is now, or a tombstone. The last line of an id
 * wins. When more than half of the lines are outdated, the file is rewritten atomically with
 * the current entries only. Every access holds a lock on {@code memory.jsonl.lock}, so the CLI
 * and {@code harness serve} can share the file. A corrupted line is skipped with a warning.
 */
@Component
public class JsonlMemoryAdapter implements MemoryPort {

  /** Fewest lines before the file is rewritten; small files are left alone. */
  static final int REWRITE_MIN_LINES = 32;

  private static final Logger log = LoggerFactory.getLogger(JsonlMemoryAdapter.class);
  private static final Comparator<MemoryEntry> BY_CREATION =
      Comparator.comparing(MemoryEntry::createdAt).thenComparing(entry -> entry.id().toString());

  private final Path file;
  private final Path lockFile;
  private final JsonMapper jsonMapper;
  private final JsonlMemoryLineMapper lineMapper;
  private final Object monitor = new Object();

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the memory file
   * @param jsonMapper mapper of the JSONL files
   * @param lineMapper converts entries and lines
   */
  public JsonlMemoryAdapter(HarnessProperties properties,
      @Qualifier("jsonlMapper") JsonMapper jsonMapper, JsonlMemoryLineMapper lineMapper) {
    this.file = properties.memoryFile().toAbsolutePath().normalize();
    this.lockFile = file.resolveSibling(file.getFileName() + ".lock");
    this.jsonMapper = jsonMapper;
    this.lineMapper = lineMapper;
  }

  @Override
  public List<MemoryEntry> findAll() {
    return locked(() -> current(readLines()));
  }

  @Override
  public void save(MemoryEntry entry) {
    append(lineMapper.toLine(entry));
  }

  @Override
  public void delete(MemoryId id) {
    append(lineMapper.toTombstone(id));
  }

  private void append(JsonlMemoryLine line) {
    locked(() -> {
      try {
        Files.writeString(file, serialize(List.of(line)), StandardCharsets.UTF_8,
            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
      } catch (IOException e) {
        throw new UncheckedIOException("Cannot write " + file + ": " + e.getMessage(), e);
      }
      compactIfOutdated();
      return null;
    });
  }

  private void compactIfOutdated() {
    List<JsonlMemoryLine> lines = readLines();
    List<MemoryEntry> entries = current(lines);
    if (lines.size() < REWRITE_MIN_LINES || lines.size() <= 2 * entries.size()) {
      return;
    }
    try {
      Path temporary = Files.createTempFile(file.getParent(), "memory", ".tmp");
      Files.writeString(temporary,
          serialize(entries.stream().map(lineMapper::toLine).toList()), StandardCharsets.UTF_8);
      Files.move(temporary, file,
          StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      log.info("Rewrote {}: {} lines, {} entries", file, lines.size(), entries.size());
    } catch (IOException e) {
      log.warn("Cannot rewrite {}: {}", file, e.getMessage());
    }
  }

  private List<MemoryEntry> current(List<JsonlMemoryLine> lines) {
    Map<String, MemoryEntry> entries = new LinkedHashMap<>();
    for (JsonlMemoryLine line : lines) {
      if (Boolean.TRUE.equals(line.deleted())) {
        entries.remove(line.id());
      } else if (line.scope() == null || line.text() == null || line.createdAt() == null
          || line.updatedAt() == null) {
        log.warn("Skipping incomplete memory entry {} in {}", line.id(), file);
      } else {
        toEntry(line, entries);
      }
    }
    List<MemoryEntry> sorted = new ArrayList<>(entries.values());
    sorted.sort(BY_CREATION);
    return sorted;
  }

  private void toEntry(JsonlMemoryLine line, Map<String, MemoryEntry> entries) {
    try {
      entries.put(line.id(), lineMapper.toEntry(line));
    } catch (IllegalArgumentException e) {
      log.warn("Skipping memory entry {} in {}: {}", line.id(), file, e.getMessage());
    }
  }

  private List<JsonlMemoryLine> readLines() {
    if (!Files.isRegularFile(file)) {
      return List.of();
    }
    List<String> raw;
    try {
      raw = Files.readAllLines(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file + ": " + e.getMessage(), e);
    }
    List<JsonlMemoryLine> parsed = new ArrayList<>(raw.size());
    for (int i = 0; i < raw.size(); i++) {
      String text = raw.get(i);
      if (text.isBlank()) {
        continue;
      }
      try {
        parsed.add(jsonMapper.readValue(text, JsonlMemoryLine.class));
      } catch (JacksonException e) {
        log.warn("Skipping corrupted line {} of {}: {}", i + 1, file, e.getOriginalMessage());
      }
    }
    return parsed;
  }

  private String serialize(List<JsonlMemoryLine> lines) {
    StringBuilder text = new StringBuilder();
    for (JsonlMemoryLine line : lines) {
      text.append(jsonMapper.writeValueAsString(line)).append('\n');
    }
    return text.toString();
  }

  private <T> T locked(Supplier<T> action) {
    synchronized (monitor) {
      try {
        Path parent = file.getParent();
        if (parent != null) {
          Files.createDirectories(parent);
        }
        try (FileChannel channel = FileChannel.open(lockFile,
            StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
          FileLock lock = channel.lock();
          try {
            return action.get();
          } finally {
            lock.release();
          }
        }
      } catch (IOException e) {
        throw new UncheckedIOException("Cannot lock " + lockFile + ": " + e.getMessage(), e);
      }
    }
  }
}
