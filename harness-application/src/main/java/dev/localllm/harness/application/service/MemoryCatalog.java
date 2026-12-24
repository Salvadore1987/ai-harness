package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.AmbiguousMemoryReferenceException;
import dev.localllm.harness.application.exception.InvalidMemoryTextException;
import dev.localllm.harness.application.exception.MemoryEntryNotFoundException;
import dev.localllm.harness.application.model.AgentMemory;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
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
  private static final Comparator<MemoryEntry> BY_AGENT = Comparator.comparing(
      (MemoryEntry entry) -> Objects.toString(entry.agent(), ""));

  private final MemoryPort memoryPort;
  private final ProjectDirectoryPort projectDirectoryPort;
  private final MemoryVectors vectors;

  /**
   * Creates the catalog.
   *
   * @param memoryPort storage of the entries
   * @param projectDirectoryPort tells a project from a chat
   * @param vectors finds the entries close to a question
   */
  public MemoryCatalog(MemoryPort memoryPort, ProjectDirectoryPort projectDirectoryPort,
      MemoryVectors vectors) {
    this.memoryPort = memoryPort;
    this.projectDirectoryPort = projectDirectoryPort;
    this.vectors = vectors;
  }

  /**
   * Lists the shared entries a session sees: the global ones, then those of its project. The own
   * entries of agents are not among them.
   *
   * @param workingDirectory directory of the session; {@code null} for the whole memory, with
   *     the projects ordered by path
   * @return entries, each group in the order they were saved
   */
  public List<MemoryEntry> visible(@Nullable Path workingDirectory) {
    return visible(workingDirectory, entry -> entry.agent() == null);
  }

  /**
   * Lists the own entries of an agent, those of its scope only.
   *
   * @param memory memory of the agent
   * @param workingDirectory directory of the session
   * @return entries in the order they were saved
   */
  public List<MemoryEntry> ofAgent(AgentMemory memory, Path workingDirectory) {
    return visible(workingDirectory, entry -> memory.agent().equals(entry.agent())
        && memory.scope() == entry.scope());
  }

  /**
   * Lists what a person sees: the shared entries, then the own entries of every agent.
   *
   * @param workingDirectory directory of the session; {@code null} for the whole memory
   * @return shared entries as {@link #visible(Path)} lists them, then the agents by name
   */
  public List<MemoryEntry> withAgents(@Nullable Path workingDirectory) {
    List<MemoryEntry> entries = visible(workingDirectory, entry -> true);
    // A stable sort: the order of the scopes stays within every agent.
    entries.sort(BY_AGENT);
    return entries;
  }

  private List<MemoryEntry> visible(@Nullable Path workingDirectory,
      Predicate<MemoryEntry> filter) {
    List<MemoryEntry> global = new ArrayList<>();
    List<MemoryEntry> projects = new ArrayList<>();
    Optional<Path> project = workingDirectory == null
        ? Optional.empty() : projectDirectoryPort.project(workingDirectory);
    for (MemoryEntry entry : memoryPort.findAll().stream().filter(filter).toList()) {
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
   * Saves an entry and embeds it for the choice by a question.
   *
   * @param entry new or changed entry
   */
  public void save(MemoryEntry entry) {
    memoryPort.save(entry);
    vectors.refresh();
  }

  /**
   * Orders entries by their similarity to a question.
   *
   * @param entries entries a session sees
   * @param question text of the user
   * @return the entries, closest first; empty if they cannot be compared
   */
  public List<MemoryEntry> closest(List<MemoryEntry> entries, String question) {
    Map<MemoryId, MemoryEntry> byId = entries.stream()
        .collect(Collectors.toMap(MemoryEntry::id, Function.identity()));
    return vectors.closest(question).stream()
        .map(byId::get).filter(Objects::nonNull).toList();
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
    return resolve(reference, entry -> true);
  }

  /**
   * Finds the entry a reference names in one memory only.
   *
   * @param reference full id or its short form
   * @param agent agent whose own memory it is; {@code null} for the shared memory
   * @return the entry
   * @throws MemoryEntryNotFoundException if no entry of this memory matches
   * @throws AmbiguousMemoryReferenceException if several of them share the short form
   */
  public MemoryEntry resolve(String reference, @Nullable String agent) {
    return resolve(reference, entry -> Objects.equals(agent, entry.agent()));
  }

  private MemoryEntry resolve(String reference, Predicate<MemoryEntry> filter) {
    List<MemoryEntry> matching = memoryPort.findAll().stream()
        .filter(filter)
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
