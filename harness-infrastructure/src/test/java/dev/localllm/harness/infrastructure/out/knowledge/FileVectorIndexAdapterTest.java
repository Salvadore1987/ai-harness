package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeCollectionId;
import dev.localllm.harness.application.model.SearchHit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class FileVectorIndexAdapterTest {

  private static final int DIMENSIONS = 4;

  @TempDir
  private Path home;
  private final KnowledgeCollectionId collection = KnowledgeCollectionId.newId();

  @Test
  void search_IndexedDocuments_ReturnsClosestFirstWithTheirChunks() {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    index.put(collection, "a.md", "sha-a",
        List.of(chunk("a.md", "alpha"), chunk("a.md", "beta")),
        List.of(axis(0), axis(1)));
    index.put(collection, "b.md", "sha-b", List.of(chunk("b.md", "gamma")), List.of(axis(2)));

    // Act
    List<SearchHit> hits = adapter().search(collection, new float[] {0.6f, 0.8f, 0, 0}, 2);

    // Assert
    assertThat(hits).extracting(hit -> hit.chunk().text()).containsExactly("beta", "alpha");
    assertThat(hits.getFirst().score()).isCloseTo(0.8, within(1e-6));
    assertThat(hits.getFirst().collection()).isEqualTo(collection);
    assertThat(hits.getFirst().chunk()).isEqualTo(chunk("a.md", "beta"));
  }

  @Test
  void documents_ReindexedAndRemovedDocuments_LastLineWins() {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    index.put(collection, "a.md", "old", List.of(chunk("a.md", "old")), List.of(axis(0)));
    index.put(collection, "b.md", "sha-b", List.of(chunk("b.md", "gone")), List.of(axis(1)));
    index.put(collection, "a.md", "new", List.of(chunk("a.md", "new")), List.of(axis(2)));
    index.remove(collection, "b.md");
    index.remove(collection, "unknown.md");

    // Act & Assert
    assertThat(index.documents(collection)).containsExactly(java.util.Map.entry("a.md", "new"));
    assertThat(index.search(collection, axis(0), 5))
        .extracting(hit -> hit.chunk().text()).containsExactly("new");
  }

  @Test
  void sizeBytes_IndexedCollection_SumsItsFiles() throws IOException {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    long empty = index.sizeBytes(collection);
    putDocument(index, "a.md", 2, 0);

    // Act
    long size = index.sizeBytes(collection);

    // Assert
    assertThat(empty).isZero();
    assertThat(size).isEqualTo(Files.size(file("vectors.f32")) + Files.size(file("chunks.jsonl"))
        + Files.size(file("files.jsonl")));
  }

  @Test
  void put_MostRowsDead_CompactsKeepingTheOrderOfLiveRows() throws IOException {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    putDocument(index, "a.md", 10, 0);
    putDocument(index, "b.md", 10, 1);
    putDocument(index, "a.md", 10, 2);
    putDocument(index, "a.md", 10, 2);

    // Act
    putDocument(index, "a.md", 10, 3);

    // Assert
    assertThat(Files.size(file("vectors.f32"))).isEqualTo(20L * DIMENSIONS * Float.BYTES);
    assertThat(lines("chunks.jsonl")).hasSize(20);
    assertThat(lines("files.jsonl")).containsExactly(
        "{\"path\":\"b.md\",\"sha256\":\"sha\",\"ordinals\":[0,1,2,3,4,5,6,7,8,9]}",
        "{\"path\":\"a.md\",\"sha256\":\"sha\","
            + "\"ordinals\":[10,11,12,13,14,15,16,17,18,19]}");
    assertThat(index.search(collection, axis(1), 10))
        .extracting(hit -> hit.chunk().text())
        .containsExactlyInAnyOrder("b.md 0", "b.md 1", "b.md 2", "b.md 3", "b.md 4", "b.md 5",
            "b.md 6", "b.md 7", "b.md 8", "b.md 9");
    assertThat(index.search(collection, axis(3), 1))
        .extracting(hit -> hit.chunk().source()).containsExactly("a.md");
    assertThat(file("compact.done")).doesNotExist();
  }

  @Test
  void chunks_ReindexedAndRemovedDocuments_ReturnsLiveOnesWithTheirVectors() {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    index.put(collection, "a.md", "old", List.of(chunk("a.md", "old")), List.of(axis(0)));
    index.put(collection, "b.md", "sha-b", List.of(chunk("b.md", "beta")), List.of(axis(1)));
    index.put(collection, "c.md", "sha-c", List.of(chunk("c.md", "gone")), List.of(axis(2)));
    index.put(collection, "a.md", "new", List.of(chunk("a.md", "alpha")), List.of(axis(3)));
    index.remove(collection, "c.md");

    // Act
    List<IndexedChunk> chunks = index.chunks(collection, DIMENSIONS);

    // Assert
    assertThat(chunks).extracting(IndexedChunk::chunk)
        .containsExactly(chunk("b.md", "beta"), chunk("a.md", "alpha"));
    assertThat(chunks).extracting(IndexedChunk::sha256).containsExactly("sha-b", "new");
    assertThat(chunks.getFirst().vector()).containsExactly(axis(1));
    assertThat(chunks.getLast().vector()).containsExactly(axis(3));
    assertThat(index.chunks(KnowledgeCollectionId.newId(), DIMENSIONS)).isEmpty();
  }

  @Test
  void search_CorruptedLinesAndCutVectorRow_AreSkipped() throws IOException {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    index.put(collection, "a.md", "sha-a", List.of(chunk("a.md", "alpha")), List.of(axis(0)));
    Files.writeString(file("chunks.jsonl"), "{not json\n", StandardCharsets.UTF_8,
        StandardOpenOption.APPEND);
    Files.writeString(file("files.jsonl"), "{\"path\":\"x\"}\n", StandardCharsets.UTF_8,
        StandardOpenOption.APPEND);
    Files.write(file("vectors.f32"), new byte[] {1, 2, 3}, StandardOpenOption.APPEND);
    index.put(collection, "b.md", "sha-b", List.of(chunk("b.md", "beta")), List.of(axis(1)));

    // Act
    List<SearchHit> hits = index.search(collection, axis(1), 1);

    // Assert
    assertThat(hits).extracting(hit -> hit.chunk().text()).containsExactly("beta");
    assertThat(Files.size(file("vectors.f32"))).isEqualTo(2L * DIMENSIONS * Float.BYTES);
  }

  @Test
  void search_CompactionCutAfterItsMarker_IsFinished() throws IOException {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    index.put(collection, "a.md", "sha-a", List.of(chunk("a.md", "alpha")), List.of(axis(0)));
    for (String name : List.of("vectors.f32", "chunks.jsonl", "files.jsonl")) {
      Files.copy(file(name), file(name + ".compact"));
    }
    Files.createFile(file("compact.done"));
    Files.move(file("vectors.f32.compact"), file("vectors.f32"),
        StandardCopyOption.REPLACE_EXISTING);
    Files.writeString(file("files.jsonl"), "");

    // Act
    List<SearchHit> hits = index.search(collection, axis(0), 1);

    // Assert
    assertThat(hits).extracting(hit -> hit.chunk().text()).containsExactly("alpha");
    assertThat(file("compact.done")).doesNotExist();
    assertThat(file("files.jsonl.compact")).doesNotExist();
  }

  @Test
  void search_CompactionCutBeforeItsMarker_IsDropped() throws IOException {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    index.put(collection, "a.md", "sha-a", List.of(chunk("a.md", "alpha")), List.of(axis(0)));
    Files.writeString(file("files.jsonl.compact"), "");

    // Act
    List<SearchHit> hits = index.search(collection, axis(0), 1);

    // Assert
    assertThat(hits).hasSize(1);
    assertThat(file("files.jsonl.compact")).doesNotExist();
  }

  @Test
  void put_TwoProcessesAtOnce_KeepEveryDocumentWithItsVector() throws Exception {
    // Arrange
    int perProcess = 20;
    int dimensions = 2 * perProcess;
    String java = ProcessHandle.current().info().command().orElse("java");
    Process child = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
        KnowledgeIndexWriter.class.getName(), home.toString(), collection.toString(),
        String.valueOf(perProcess), String.valueOf(perProcess), String.valueOf(dimensions))
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .start();

    // Act
    KnowledgeIndexWriter.write(adapter(), collection, 0, perProcess, dimensions);
    assertThat(child.waitFor(60, TimeUnit.SECONDS)).isTrue();

    // Assert
    assertThat(child.exitValue()).isZero();
    FileVectorIndexAdapter index = adapter();
    assertThat(index.documents(collection)).hasSize(dimensions);
    for (int doc = 0; doc < dimensions; doc++) {
      float[] query = new float[dimensions];
      query[doc] = 1;
      assertThat(index.search(collection, query, 1))
          .extracting(hit -> hit.chunk().text()).containsExactly("text " + doc);
    }
  }

  @Test
  void drop_Collection_DeletesItsFolder() {
    // Arrange
    FileVectorIndexAdapter index = adapter();
    index.put(collection, "a.md", "sha-a", List.of(chunk("a.md", "alpha")), List.of(axis(0)));

    // Act
    index.drop(collection);

    // Assert
    assertThat(home.resolve("knowledge").resolve(collection.toString())).doesNotExist();
    assertThat(index.search(collection, axis(0), 1)).isEmpty();
  }

  private void putDocument(FileVectorIndexAdapter index, String path, int chunks, int axis) {
    List<KnowledgeChunk> list = new ArrayList<>();
    List<float[]> vectors = new ArrayList<>();
    for (int i = 0; i < chunks; i++) {
      list.add(chunk(path, path + " " + i));
      vectors.add(axis(axis));
    }
    index.put(collection, path, "sha", list, vectors);
  }

  private FileVectorIndexAdapter adapter() {
    return KnowledgeIndexWriter.adapter(home);
  }

  private Path file(String name) {
    return home.resolve("knowledge").resolve(collection.toString()).resolve(name);
  }

  private List<String> lines(String name) throws IOException {
    return Files.readAllLines(file(name), StandardCharsets.UTF_8);
  }

  private static KnowledgeChunk chunk(String path, String text) {
    return new KnowledgeChunk(path, text, 1, 2, "Title");
  }

  private static float[] axis(int axis) {
    float[] vector = new float[DIMENSIONS];
    vector[axis] = 1;
    return vector;
  }
}
