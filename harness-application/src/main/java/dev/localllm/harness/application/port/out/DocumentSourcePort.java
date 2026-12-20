package dev.localllm.harness.application.port.out;

import java.nio.file.Path;
import java.util.List;

import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.SourceDocument;

/**
 * Reads the documents of a knowledge source, skipping ignored, binary and secret files.
 */
public interface DocumentSourcePort {

  /**
   * Makes a folder or file source of an existing path.
   *
   * @param path absolute path of a folder or file
   * @return a {@code FOLDER} or {@code FILE} source
   * @throws dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException if the
   *     path does not exist
   */
  KnowledgeSource locate(Path path);

  /**
   * Lists the documents of a source.
   *
   * @param source the source
   * @return its documents with their content hashes
   */
  List<SourceDocument> documents(KnowledgeSource source);

  /**
   * Reads a document as text.
   *
   * @param source the source
   * @param path document path from {@link #documents}
   * @return its text
   */
  String read(KnowledgeSource source, String path);
}
