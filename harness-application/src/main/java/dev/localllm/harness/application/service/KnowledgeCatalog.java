package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.CollectionNotFoundException;
import dev.localllm.harness.application.exception.InvalidCollectionNameException;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.application.port.out.ProjectDirectoryPort;

/**
 * Rules of the knowledge base shared by its use cases: which collections a session sees, how a
 * name finds a collection and what name a collection may have.
 */
public class KnowledgeCatalog {

  private static final Pattern SLUG = Pattern.compile("[a-z0-9-]{1,48}");

  private static final int MAX_NAME = 48;

  private static final Comparator<KnowledgeCollection> BY_PROJECT = Comparator.comparing(
      (KnowledgeCollection collection) -> Objects.toString(collection.project(), ""));

  private final KnowledgeCatalogPort catalogPort;
  private final ProjectDirectoryPort projectDirectoryPort;

  /**
   * Creates the catalog.
   *
   * @param catalogPort storage of the collection manifests
   * @param projectDirectoryPort tells a project from a chat
   */
  public KnowledgeCatalog(KnowledgeCatalogPort catalogPort,
      ProjectDirectoryPort projectDirectoryPort) {
    this.catalogPort = catalogPort;
    this.projectDirectoryPort = projectDirectoryPort;
  }

  /**
   * Lists the collections a session sees: the global ones, then those of its project.
   *
   * @param workingDirectory directory of the session; {@code null} for every collection, with
   *     the projects ordered by path
   * @return collections, each group in the order they were created
   */
  public List<KnowledgeCollection> visible(@Nullable Path workingDirectory) {
    List<KnowledgeCollection> global = new ArrayList<>();
    List<KnowledgeCollection> projects = new ArrayList<>();
    Optional<Path> project = workingDirectory == null
        ? Optional.empty() : projectDirectoryPort.project(workingDirectory);
    for (KnowledgeCollection collection : catalogPort.findAll()) {
      if (collection.scope() == KnowledgeScope.GLOBAL) {
        global.add(collection);
      } else if (workingDirectory == null
          || project.map(directory -> directory.equals(collection.project())).orElse(false)) {
        projects.add(collection);
      }
    }
    projects.sort(BY_PROJECT);
    global.addAll(projects);
    return global;
  }

  /**
   * Lists the collections the searches of a session use: the enabled ones it sees.
   *
   * @param workingDirectory directory of the session
   * @return collections in the order of {@link #visible(Path)}
   */
  public List<KnowledgeCollection> searchable(Path workingDirectory) {
    return visible(workingDirectory).stream().filter(KnowledgeCollection::enabled).toList();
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
   * Finds a collection the session sees by name; a project collection wins over a global one
   * with the same name. The full id names any collection, whatever the directory: a client that
   * lists them all can reach a hidden one or one whose project is gone.
   *
   * @param name collection name or id
   * @param workingDirectory directory of the session
   * @return the collection
   * @throws CollectionNotFoundException if the session sees no collection with that name
   */
  public KnowledgeCollection resolve(String name, Path workingDirectory) {
    String stripped = name.strip();
    Optional<KnowledgeCollection> byId = catalogPort.findAll().stream()
        .filter(collection -> collection.id().toString().equals(stripped))
        .findFirst();
    if (byId.isPresent()) {
      return byId.get();
    }
    List<KnowledgeCollection> matching = visible(workingDirectory).stream()
        .filter(collection -> collection.name().equals(stripped))
        .toList();
    if (matching.isEmpty()) {
      throw new CollectionNotFoundException(stripped);
    }
    return matching.getLast();
  }

  /**
   * Checks the name of a new collection.
   *
   * @param name name as typed
   * @param scope scope of the new collection
   * @param project project of a {@link KnowledgeScope#PROJECT} collection
   * @return trimmed name
   * @throws InvalidCollectionNameException if it is not a slug or is taken in the scope
   */
  public String name(String name, KnowledgeScope scope, @Nullable Path project) {
    String stripped = name.strip();
    if (!SLUG.matcher(stripped).matches()) {
      throw new InvalidCollectionNameException(
          stripped + " is not 1-48 lowercase letters, digits and dashes");
    }
    if (isTaken(stripped, scope, project)) {
      throw new InvalidCollectionNameException(stripped + " is taken");
    }
    return stripped;
  }

  /**
   * Chooses the name of an imported collection: its own, or with a number if that is taken.
   *
   * @param name wanted name
   * @param scope scope of the new collection
   * @param project project of a {@link KnowledgeScope#PROJECT} collection
   * @return free name
   * @throws InvalidCollectionNameException if the wanted name is not a slug
   */
  public String freeName(String name, KnowledgeScope scope, @Nullable Path project) {
    String candidate = name;
    for (int number = 2; isTaken(candidate, scope, project); number++) {
      String suffix = "-" + number;
      candidate = name.substring(0, Math.min(name.length(), MAX_NAME - suffix.length())) + suffix;
    }
    return name(candidate, scope, project);
  }

  private boolean isTaken(String name, KnowledgeScope scope, @Nullable Path project) {
    return catalogPort.findAll().stream()
        .anyMatch(collection -> collection.name().equals(name)
            && collection.scope() == scope && Objects.equals(collection.project(), project));
  }
}
