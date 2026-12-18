package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.AmbiguousMemoryReferenceException;
import dev.localllm.harness.application.exception.InvalidMemoryTextException;
import dev.localllm.harness.application.exception.MemoryEntryNotFoundException;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.port.out.MemoryPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;

/**
 * Rules of the long-term memory shared by its use cases: which entries a session sees, how a
 * reference names an entry and what text an entry may have.
 */
public class MemoryCatalog {

  /** Longest text of one entry; the whole memory shares a few thousand characters. */
  public static final int MAX_TEXT_LENGTH = 1000;

  private static final Comparator<MemoryEntry> BY_PROJECT = Comparator.comparing(
      (MemoryEntry entry) -> Objects.toString(entry.project(), ""));

  private final MemoryPort memoryPort;
  private final ProjectDirectoryPort projectDirectoryPort;

  /**
   * Creates the catalog.
   *
   * @param memoryPort storage of the entries
   * @param projectDirectoryPort tells a project from a chat
   */
  public MemoryCatalog(MemoryPort memoryPort, ProjectDirectoryPort projectDirectoryPort) {
    this.memoryPort = memoryPort;
    this.projectDirectoryPort = projectDirectoryPort;
  }

  /**
   * Lists the entries a session sees: the global ones, then those of its project.
   *
   * @param workingDirectory directory of the session; {@code null} for the whole memory, with
   *     the projects ordered by path
   * @return entries, each group in the order they were saved
   */
  public List<MemoryEntry> visible(@Nullable Path workingDirectory) {
    List<MemoryEntry> all = memoryPort.findAll();
    List<MemoryEntry> global = new ArrayList<>();
    List<MemoryEntry> projects = new ArrayList<>();
    Optional<Path> project = workingDirectory == null
        ? Optional.empty() : projectDirectoryPort.project(workingDirectory);
    for (MemoryEntry entry : all) {
      if (entry.scope() == MemoryScope.GLOBAL) {
        global.add(entry);
      } else if (workingDirectory == null
          || project.map(directory -> directory.equals(entry.project())).orElse(false)) {
        projects.add(entry);
      }
    }
    projects.sort(BY_PROJECT);
    global.addAll(projects);
    return global;
  }

  /**
   * Finds the project of a working directory.
   *
   * @param workingDirectory directory of the session
   * @return the project directory; empty for a chat
   */
  public Optional<Path> project(Path workingDirectory) {
    return projectDirectoryPort.project(workingDirectory);
  }

  /**
   * Finds the entry a reference names.
   *
   * @param reference full id or its short form
   * @return the entry
   * @throws MemoryEntryNotFoundException if no entry matches
   * @throws AmbiguousMemoryReferenceException if several entries share the short form
   */
  public MemoryEntry resolve(String reference) {
    List<MemoryEntry> matching = memoryPort.findAll().stream()
        .filter(entry -> entry.id().matches(reference))
        .toList();
    if (matching.isEmpty()) {
      throw new MemoryEntryNotFoundException(reference.strip());
    }
    if (matching.size() > 1) {
      throw new AmbiguousMemoryReferenceException(reference.strip());
    }
    return matching.getFirst();
  }

  /**
   * Checks and trims the text of an entry.
   *
   * @param text text as typed
   * @return trimmed text
   * @throws InvalidMemoryTextException if it is blank or longer than {@value #MAX_TEXT_LENGTH}
   */
  public String text(String text) {
    String stripped = text.strip();
    if (stripped.isEmpty()) {
      throw new InvalidMemoryTextException("the text is empty");
    }
    if (stripped.length() > MAX_TEXT_LENGTH) {
      throw new InvalidMemoryTextException(
          "the text is longer than " + MAX_TEXT_LENGTH + " characters");
    }
    return stripped;
  }
}
