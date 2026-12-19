package dev.localllm.harness.application.fixture;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException;
import dev.localllm.harness.application.model.KnowledgeBundle;
import dev.localllm.harness.application.model.KnowledgeExportFormat;
import dev.localllm.harness.application.port.out.KnowledgeBundlePort;

/**
 * Bundles kept by their file.
 */
public final class InMemoryKnowledgeBundlePort implements KnowledgeBundlePort {

  private final Map<Path, KnowledgeBundle> bundles = new HashMap<>();

  @Override
  public void write(Path file, KnowledgeBundle bundle, KnowledgeExportFormat format) {
    bundles.put(file, bundle);
  }

  @Override
  public KnowledgeBundle read(Path file) {
    KnowledgeBundle bundle = bundles.get(file);
    if (bundle == null) {
      throw new KnowledgeSourceNotFoundException(file.toString());
    }
    return bundle;
  }
}
