package dev.localllm.harness.application.port.out;

import java.nio.file.Path;

import dev.localllm.harness.application.model.KnowledgeBundle;
import dev.localllm.harness.application.model.KnowledgeExportFormat;

/**
 * Files a collection is carried to other systems in.
 */
public interface KnowledgeBundlePort {

  /**
   * Writes a bundle, creating missing parent directories and replacing the file.
   *
   * @param file absolute file path
   * @param bundle what to write
   * @param format file format
   */
  void write(Path file, KnowledgeBundle bundle, KnowledgeExportFormat format);

  /**
   * Reads a {@link KnowledgeExportFormat#BUNDLE} file.
   *
   * @param file absolute file path
   * @return the bundle
   * @throws dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException if there
   *     is no such file
   * @throws dev.localllm.harness.application.exception.KnowledgeBundleFormatException if it is
   *     another format or version, or is damaged
   */
  KnowledgeBundle read(Path file);
}
