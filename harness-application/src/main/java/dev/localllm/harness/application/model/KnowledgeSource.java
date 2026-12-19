package dev.localllm.harness.application.model;

import java.nio.file.Path;

/**
 * Where a collection takes its documents from.
 *
 * @param kind what the source points at
 * @param location absolute path of a folder or file; session id of a session; name of the source
 *     in the bundle it was imported from
 */
public record KnowledgeSource(KnowledgeSourceKind kind, String location) {

  /**
   * A folder source.
   *
   * @param folder the folder
   * @return the source
   */
  public static KnowledgeSource folder(Path folder) {
    return new KnowledgeSource(KnowledgeSourceKind.FOLDER, folder.toString());
  }

  /**
   * A single-file source.
   *
   * @param file the file
   * @return the source
   */
  public static KnowledgeSource file(Path file) {
    return new KnowledgeSource(KnowledgeSourceKind.FILE, file.toString());
  }

  /**
   * A saved session source.
   *
   * @param sessionId the session
   * @return the source
   */
  public static KnowledgeSource session(SessionId sessionId) {
    return new KnowledgeSource(KnowledgeSourceKind.SESSION, sessionId.toString());
  }
}
