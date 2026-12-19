package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.exception.KnowledgeBundleFormatException;
import dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException;
import dev.localllm.harness.application.model.ChunkingPolicy;
import dev.localllm.harness.application.model.EmbeddingProfile;
import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeBundle;
import dev.localllm.harness.application.model.KnowledgeChunk;
import dev.localllm.harness.application.model.KnowledgeExportFormat;
import dev.localllm.harness.application.model.KnowledgeScope;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.KnowledgeSourceKind;
import dev.localllm.harness.infrastructure.out.knowledge.mapper.KnowledgeBundleMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ZipKnowledgeBundleAdapterTest {

  private static final String SESSION = "0198c0de-0000-7000-8000-000000000001";

  @TempDir
  private Path folder;
  private final ZipKnowledgeBundleAdapter adapter = new ZipKnowledgeBundleAdapter(
      JsonMapper.builder().build(), Mappers.getMapper(KnowledgeBundleMapper.class));

  @Test
  void read_WrittenBundle_RestoresIt() throws IOException {
    // Arrange
    Path file = folder.resolve("new/docs.zip");
    KnowledgeBundle bundle = bundle(true);

    // Act
    adapter.write(file, bundle, KnowledgeExportFormat.BUNDLE);
    KnowledgeBundle restored = adapter.read(file);

    // Assert
    assertThat(restored).usingRecursiveComparison().isEqualTo(bundle);
    try (FileSystem zip = open(file)) {
      byte[] npy = Files.readAllBytes(zip.getPath("vectors.npy"));
      assertThat(npy).hasSize(128 + 2 * 3 * Float.BYTES);
      assertThat(new String(npy, 10, 118, StandardCharsets.US_ASCII))
          .startsWith("{'descr': '<f4', 'fortran_order': False, 'shape': (2, 3), }")
          .endsWith(" \n");
      assertThat(Files.readString(zip.getPath("README.md")))
          .startsWith("# База знаний «docs»").contains("## Qdrant");
      assertThat(Files.readString(zip.getPath("chunks.jsonl")))
          .contains("\"sessionId\":\"" + SESSION + "\"").doesNotContain("embedding");
    }
    assertThat(file.getParent()).isDirectoryContaining(path -> path.equals(file))
        .isDirectoryNotContaining("glob:**.tmp");
  }

  @Test
  void read_BundleWithoutVectors_HasNone() {
    // Arrange
    Path file = folder.resolve("docs.zip");
    adapter.write(file, bundle(false), KnowledgeExportFormat.BUNDLE);

    // Act
    KnowledgeBundle restored = adapter.read(file);

    // Assert
    assertThat(restored.hasVectors()).isFalse();
    assertThat(restored.chunks()).hasSize(2);
  }

  @Test
  void write_Jsonl_PutsTheVectorIntoEveryLine() throws IOException {
    // Arrange
    Path file = folder.resolve("docs.jsonl");

    // Act
    adapter.write(file, bundle(true), KnowledgeExportFormat.JSONL);

    // Assert
    assertThat(Files.readAllLines(file)).hasSize(2).first().isEqualTo(
        "{\"id\":\"id-1\",\"text\":\"альфа\",\"metadata\":{\"source\":\"docs\","
            + "\"path\":\"docs/a.md\",\"startLine\":1,\"endLine\":2,\"title\":\"A\","
            + "\"sha256\":\"sha-a\"},\"embedding\":[1.0,0.0,0.0]}");
    assertThatThrownBy(() -> adapter.read(file))
        .isInstanceOf(KnowledgeBundleFormatException.class);
  }

  @ParameterizedTest
  @CsvSource({
      "manifest.json, '\"version\" : 1', '\"version\" : 2', version 2",
      "manifest.json, '\"chunks\" : 2', '\"chunks\" : 3', the manifest says 3",
      "manifest.json, '\"dimensions\" : 3', '\"dimensions\" : 4', the manifest says 2 x 4",
      "manifest.json, '\"maxChars\" : 1500', '\"maxChars\" : 0', invalid chunking",
      "manifest.json, '\"GLOBAL\"', '\"PLANET\"', PLANET",
      "manifest.json, '{', '', manifest",
      "chunks.jsonl, '\"docs/a.md\"', '\"/etc/a.md\"', line 1",
      "chunks.jsonl, '\"sha256\":\"sha-a\"', '\"sha256\":null', line 1",
  })
  void read_DamagedEntry_ThrowsKnowledgeBundleFormat(String entry, String found,
      String replacement, String message) throws IOException {
    // Arrange
    Path file = folder.resolve("docs.zip");
    adapter.write(file, bundle(true), KnowledgeExportFormat.BUNDLE);
    try (FileSystem zip = open(file)) {
      String text = Files.readString(zip.getPath(entry));
      assertThat(text).contains(found);
      Files.writeString(zip.getPath(entry), text.replace(found, replacement));
    }

    // Act & Assert
    assertThatThrownBy(() -> adapter.read(file))
        .isInstanceOf(KnowledgeBundleFormatException.class)
        .hasMessageContaining(message.equals("manifest") ? "docs.zip" : message);
  }

  @Test
  void read_CutVectors_ThrowsKnowledgeBundleFormat() throws IOException {
    // Arrange
    Path file = folder.resolve("docs.zip");
    adapter.write(file, bundle(true), KnowledgeExportFormat.BUNDLE);
    try (FileSystem zip = open(file)) {
      byte[] npy = Files.readAllBytes(zip.getPath("vectors.npy"));
      Files.write(zip.getPath("vectors.npy"), Arrays.copyOf(npy, npy.length - 1));
    }

    // Act & Assert
    assertThatThrownBy(() -> adapter.read(file))
        .isInstanceOf(KnowledgeBundleFormatException.class);
  }

  @Test
  void read_CutArchiveOrMissingFile_TellsThemApart() throws IOException {
    // Arrange
    Path file = folder.resolve("docs.zip");
    adapter.write(file, bundle(true), KnowledgeExportFormat.BUNDLE);
    byte[] whole = Files.readAllBytes(file);
    Files.write(file, Arrays.copyOf(whole, whole.length / 2));

    // Act & Assert
    assertThatThrownBy(() -> adapter.read(file))
        .isInstanceOf(KnowledgeBundleFormatException.class);
    assertThatThrownBy(() -> adapter.read(folder.resolve("missing.zip")))
        .isInstanceOf(KnowledgeSourceNotFoundException.class);
  }

  private static FileSystem open(Path file) throws IOException {
    return FileSystems.newFileSystem(URI.create("jar:" + file.toUri()), Map.of());
  }

  private static KnowledgeBundle bundle(boolean vectors) {
    return new KnowledgeBundle("docs", KnowledgeScope.GLOBAL,
        List.of(new KnowledgeSource(KnowledgeSourceKind.FOLDER, "docs"),
            new KnowledgeSource(KnowledgeSourceKind.SESSION, SESSION)),
        new EmbeddingProfile("ollama", "qwen3-embedding:0.6b", 3, "", "query: "),
        ChunkingPolicy.DEFAULT, Instant.parse("2026-12-19T10:00:00Z"),
        List.of(
            new IndexedChunk("id-1", "sha-a", new KnowledgeChunk("docs/a.md", "альфа", 1, 2, "A"),
                vectors ? new float[] {1, 0, 0} : null),
            new IndexedChunk("id-2", "sha-b", new KnowledgeChunk(SESSION, "beta", 3, 4, null),
                vectors ? new float[] {0, 0.6f, 0.8f} : null)));
  }
}
