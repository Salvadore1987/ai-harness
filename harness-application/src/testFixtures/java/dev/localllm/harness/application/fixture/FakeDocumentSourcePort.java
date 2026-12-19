package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.SourceDocument;
import dev.localllm.harness.application.port.out.DocumentSourcePort;

/**
 * Folders, files and sessions with their documents kept in memory; the hash of a document is
 * its text.
 */
public final class FakeDocumentSourcePort implements DocumentSourcePort {

  private final Map<String, Map<String, String>> folders = new ConcurrentHashMap<>();
  private final Map<String, String> files = new ConcurrentHashMap<>();

  /**
   * Puts a document into a folder, creating the folder.
   *
   * @param folder absolute folder path
   * @param path path relative to the folder
   * @param text document text
   */
  public void put(Path folder, String path, String text) {
    folders.computeIfAbsent(folder.toString(), key -> new LinkedHashMap<>()).put(path, text);
  }

  /**
   * Removes a document from a folder.
   *
   * @param folder absolute folder path
   * @param path path relative to the folder
   */
  public void delete(Path folder, String path) {
    folders.getOrDefault(folder.toString(), new LinkedHashMap<>()).remove(path);
  }

  /**
   * Sets the text of a single file or of a session.
   *
   * @param location absolute file path or session id
   * @param text its text
   */
  public void putFile(String location, String text) {
    files.put(location, text);
  }

  @Override
  public KnowledgeSource locate(Path path) {
    if (folders.containsKey(path.toString())) {
      return KnowledgeSource.folder(path);
    }
    if (files.containsKey(path.toString())) {
      return KnowledgeSource.file(path);
    }
    throw new KnowledgeSourceNotFoundException(path.toString());
  }

  @Override
  public List<SourceDocument> documents(KnowledgeSource source) {
    return switch (source.kind()) {
      case FOLDER -> folders.getOrDefault(source.location(), Map.of()).entrySet().stream()
          .map(entry -> new SourceDocument(entry.getKey(), entry.getValue()))
          .toList();
      case FILE, SESSION -> files.containsKey(source.location())
          ? List.of(new SourceDocument(source.location(), files.get(source.location())))
          : List.of();
      case IMPORTED -> List.of();
    };
  }

  @Override
  public String read(KnowledgeSource source, String path) {
    return switch (source.kind()) {
      case FOLDER -> folders.getOrDefault(source.location(), Map.of()).getOrDefault(path, "");
      case FILE, SESSION -> files.getOrDefault(source.location(), "");
      case IMPORTED -> "";
    };
  }
}
