package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.port.out.KnowledgeCatalogPort;
import dev.localllm.harness.infrastructure.config.HarnessProperties;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeManifest;
import dev.localllm.harness.infrastructure.out.knowledge.mapper.KnowledgeFileMapper;

/**
 * Collection manifests in {@code <HARNESS_HOME>/knowledge/<id>/manifest.json}, each written
 * atomically. A manifest that cannot be read is skipped with a warning.
 */
@Component
public class FileKnowledgeCatalogAdapter implements KnowledgeCatalogPort {

  static final String MANIFEST = "manifest.json";

  private static final Logger log = LoggerFactory.getLogger(FileKnowledgeCatalogAdapter.class);

  private final Path root;
  private final JsonMapper jsonMapper;
  private final KnowledgeFileMapper fileMapper;

  /**
   * Creates the adapter.
   *
   * @param properties harness settings with the knowledge directory
   * @param jsonMapper mapper of the harness files
   * @param fileMapper converts collections and manifests
   */
  public FileKnowledgeCatalogAdapter(HarnessProperties properties,
      @Qualifier("jsonlMapper") JsonMapper jsonMapper, KnowledgeFileMapper fileMapper) {
    this.root = properties.knowledgeDirectory().toAbsolutePath().normalize();
    this.jsonMapper = jsonMapper;
    this.fileMapper = fileMapper;
  }

  @Override
  public List<KnowledgeCollection> findAll() {
    if (!Files.isDirectory(root)) {
      return List.of();
    }
    List<KnowledgeCollection> collections = new ArrayList<>();
    try (DirectoryStream<Path> folders = Files.newDirectoryStream(root, Files::isDirectory)) {
      for (Path folder : folders) {
        read(folder.resolve(MANIFEST), collections);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot list " + root + ": " + e.getMessage(), e);
    }
    // UUIDv7 ids sort in creation order.
    collections.sort(Comparator.comparing(collection -> collection.id().toString()));
    return collections;
  }

  private void read(Path manifest, List<KnowledgeCollection> collections) {
    if (!Files.isRegularFile(manifest)) {
      return;
    }
    try {
      collections.add(fileMapper.toCollection(
          jsonMapper.readValue(manifest.toFile(), KnowledgeManifest.class)));
    } catch (JacksonException | IllegalArgumentException e) {
      log.warn("Skipping collection {}: {}", manifest, e.getMessage());
    }
  }

  @Override
  public void save(KnowledgeCollection collection) {
    Path folder = root.resolve(collection.id().toString());
    try {
      Files.createDirectories(folder);
      Path temporary = Files.createTempFile(folder, "manifest", ".tmp");
      Files.writeString(temporary, jsonMapper.writerWithDefaultPrettyPrinter()
          .writeValueAsString(fileMapper.toManifest(collection)), StandardCharsets.UTF_8);
      Files.move(temporary, folder.resolve(MANIFEST),
          StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + folder + ": " + e.getMessage(), e);
    }
  }

  @Override
  public void delete(KnowledgeCollectionId id) {
    try {
      Files.deleteIfExists(root.resolve(id.toString()).resolve(MANIFEST));
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot delete collection " + id + ": " + e.getMessage(), e);
    }
  }
}
