package dev.localllm.harness.infrastructure.out.memory.mapper;

import java.nio.file.Path;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.infrastructure.out.memory.dto.JsonlMemoryLine;

/**
 * Converts memory entries to the lines of {@code memory.jsonl} and back.
 */
@Mapper
public interface JsonlMemoryLineMapper {

  /**
   * Builds the line of an entry.
   *
   * @param entry entry to store
   * @return its line
   */
  @Mapping(target = "cwd", source = "project")
  @Mapping(target = "deleted", ignore = true)
  JsonlMemoryLine toLine(MemoryEntry entry);

  /**
   * Builds the tombstone of a removed entry.
   *
   * @param id removed entry
   * @return tombstone line
   */
  @Mapping(target = "id", source = "id")
  @Mapping(target = "deleted", constant = "true")
  @Mapping(target = "scope", ignore = true)
  @Mapping(target = "cwd", ignore = true)
  @Mapping(target = "text", ignore = true)
  @Mapping(target = "agent", ignore = true)
  @Mapping(target = "createdAt", ignore = true)
  @Mapping(target = "updatedAt", ignore = true)
  JsonlMemoryLine toTombstone(MemoryId id);

  /**
   * Restores an entry from a complete line.
   *
   * @param line line with scope, text and times
   * @return the entry
   */
  @Mapping(target = "project", source = "cwd")
  MemoryEntry toEntry(JsonlMemoryLine line);

  /**
   * Writes an id as text.
   *
   * @param id identifier
   * @return its UUID text
   */
  default String toText(MemoryId id) {
    return id.toString();
  }

  /**
   * Reads an id.
   *
   * @param value UUID text
   * @return identifier
   */
  default MemoryId toMemoryId(String value) {
    return new MemoryId(UUID.fromString(value));
  }

  /**
   * Writes a directory as text.
   *
   * @param path directory; {@code null} for a global entry
   * @return its path text, or {@code null}
   */
  default @Nullable String toText(@Nullable Path path) {
    return path == null ? null : path.toString();
  }

  /**
   * Reads a directory.
   *
   * @param value path text; {@code null} for a global entry
   * @return directory, or {@code null}
   */
  default @Nullable Path toPath(@Nullable String value) {
    return value == null ? null : Path.of(value);
  }
}
