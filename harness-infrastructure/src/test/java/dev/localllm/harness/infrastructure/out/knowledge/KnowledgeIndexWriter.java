package dev.localllm.harness.infrastructure.out.knowledge;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.infrastructure.TestProperties;
import dev.localllm.harness.infrastructure.out.knowledge.mapper.KnowledgeFileMapper;

/**
 * Second process of {@link FileVectorIndexAdapterTest}: indexes one-chunk documents.
 */
public final class KnowledgeIndexWriter {

  private KnowledgeIndexWriter() {
  }

  /**
   * Writes the documents {@code doc-<first>} to {@code doc-<first + count - 1>}.
   *
   * @param args harness home, collection id, first document, document count, dimensions
   */
  public static void main(String[] args) {
    FileVectorIndexAdapter index = adapter(Path.of(args[0]));
    KnowledgeCollectionId collection = new KnowledgeCollectionId(UUID.fromString(args[1]));
    write(index, collection, Integer.parseInt(args[2]), Integer.parseInt(args[3]),
        Integer.parseInt(args[4]));
  }

  static FileVectorIndexAdapter adapter(Path home) {
    return new FileVectorIndexAdapter(TestProperties.create(home, false),
        JsonMapper.builder().build(), Mappers.getMapper(KnowledgeFileMapper.class));
  }

  /** Each document gets a vector pointing along its own axis. */
  static void write(FileVectorIndexAdapter index, KnowledgeCollectionId collection, int first,
      int count, int dimensions) {
    for (int doc = first; doc < first + count; doc++) {
      float[] vector = new float[dimensions];
      vector[doc] = 1;
      index.put(collection, "doc-" + doc, "sha-" + doc,
          List.of(new KnowledgeChunk("doc-" + doc, "text " + doc, 1, 1, null)),
          List.of(vector));
    }
  }
}
