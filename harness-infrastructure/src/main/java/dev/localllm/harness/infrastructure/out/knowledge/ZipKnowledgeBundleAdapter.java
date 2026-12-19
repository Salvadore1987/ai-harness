package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import dev.localllm.harness.application.exception.KnowledgeBundleFormatException;
import dev.localllm.harness.application.exception.KnowledgeSourceNotFoundException;
import dev.localllm.harness.application.model.IndexedChunk;
import dev.localllm.harness.application.model.KnowledgeBundle;
import dev.localllm.harness.application.model.KnowledgeExportFormat;
import dev.localllm.harness.application.model.KnowledgeSource;
import dev.localllm.harness.application.model.KnowledgeSourceKind;
import dev.localllm.harness.application.port.out.KnowledgeBundlePort;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeBundleLine;
import dev.localllm.harness.infrastructure.out.knowledge.dto.KnowledgeBundleManifest;
import dev.localllm.harness.infrastructure.out.knowledge.mapper.KnowledgeBundleMapper;

/**
 * Exported collections (ADR-012, section 7): a ZIP of {@code manifest.json},
 * {@code chunks.jsonl}, {@code vectors.npy} and {@code README.md}, or one JSONL file. A file is
 * written next to its target and moved in place, so a failed export leaves the old one.
 */
@Component
public class ZipKnowledgeBundleAdapter implements KnowledgeBundlePort {

  /** Copy of {@code docs/knowledge-export.md}, put into the resources by the build. */
  static final String RECIPES = "/knowledge/knowledge-export.md";

  private static final String MANIFEST = "manifest.json";
  private static final String CHUNKS = "chunks.jsonl";
  private static final String VECTORS = "vectors.npy";
  private static final String README = "README.md";

  private final JsonMapper jsonMapper;
  private final KnowledgeBundleMapper bundleMapper;

  /**
   * Creates the adapter.
   *
   * @param jsonMapper mapper of the harness files
   * @param bundleMapper converts bundles and their files
   */
  public ZipKnowledgeBundleAdapter(@Qualifier("jsonlMapper") JsonMapper jsonMapper,
      KnowledgeBundleMapper bundleMapper) {
    this.jsonMapper = jsonMapper;
    this.bundleMapper = bundleMapper;
  }

  @Override
  public void write(Path file, KnowledgeBundle bundle, KnowledgeExportFormat format) {
    try {
      Path folder = Objects.requireNonNull(file.getParent(), "file");
      Files.createDirectories(folder);
      Path temporary = Files.createTempFile(folder, "harness-kb", ".tmp");
      try {
        try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(temporary))) {
          switch (format) {
            case BUNDLE -> writeZip(out, bundle);
            case JSONL -> writeLines(out, bundle, true);
          }
        }
        Files.move(temporary, file,
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } finally {
        Files.deleteIfExists(temporary);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + file + ": " + e.getMessage(), e);
    }
  }

  @Override
  public KnowledgeBundle read(Path file) {
    if (!Files.isRegularFile(file)) {
      throw new KnowledgeSourceNotFoundException(file.toString());
    }
    try (ZipFile zip = new ZipFile(file.toFile())) {
      KnowledgeBundleManifest manifest = readManifest(zip);
      List<KnowledgeBundleLine> lines = readLines(zip, manifest);
      List<float[]> vectors = readVectors(zip, manifest);
      List<IndexedChunk> chunks = new ArrayList<>(lines.size());
      for (int i = 0; i < lines.size(); i++) {
        chunks.add(bundleMapper.toChunk(lines.get(i), vectors == null ? null : vectors.get(i)));
      }
      return bundleMapper.toBundle(manifest, chunks);
    } catch (ZipException | EOFException | JacksonException | IllegalArgumentException e) {
      throw new KnowledgeBundleFormatException(file + ": " + e.getMessage());
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file + ": " + e.getMessage(), e);
    }
  }

  private void writeZip(OutputStream out, KnowledgeBundle bundle) throws IOException {
    ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8);
    zip.putNextEntry(new ZipEntry(MANIFEST));
    zip.write(jsonMapper.writerWithDefaultPrettyPrinter()
        .writeValueAsBytes(bundleMapper.toManifest(bundle)));
    zip.putNextEntry(new ZipEntry(CHUNKS));
    writeLines(zip, bundle, false);
    if (bundle.hasVectors()) {
      zip.putNextEntry(new ZipEntry(VECTORS));
      NpyMatrix.write(zip, bundle.chunks().stream()
          .map(chunk -> Objects.requireNonNull(chunk.vector())).toList(),
          bundle.embedding().dimensions());
    }
    zip.putNextEntry(new ZipEntry(README));
    zip.write(readme(bundle).getBytes(StandardCharsets.UTF_8));
    zip.finish();
  }

  private void writeLines(OutputStream out, KnowledgeBundle bundle, boolean embedding)
      throws IOException {
    Set<String> sessions = bundle.sources().stream()
        .filter(source -> source.kind() == KnowledgeSourceKind.SESSION)
        .map(KnowledgeSource::location)
        .collect(Collectors.toSet());
    for (IndexedChunk chunk : bundle.chunks()) {
      String source = source(chunk.chunk().source());
      out.write(jsonMapper.writeValueAsBytes(bundleMapper.toLine(chunk, source,
          sessions.contains(source) ? source : null, embedding ? chunk.vector() : null)));
      out.write('\n');
    }
  }

  private static String readme(KnowledgeBundle bundle) throws IOException {
    try (InputStream recipes = Objects.requireNonNull(
        ZipKnowledgeBundleAdapter.class.getResourceAsStream(RECIPES), RECIPES)) {
      return """
          # База знаний «%s»

          Выгружена из local-llm harness %s. Фрагментов: %d. Модель эмбеддингов: `%s` (%d
          измерений). Векторы: %s.

          """.formatted(bundle.name(), bundle.createdAt(), bundle.chunks().size(),
          bundle.embedding().model(), bundle.embedding().dimensions(),
          bundle.hasVectors() ? "в `vectors.npy`" : "не выгружены")
          + new String(recipes.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private KnowledgeBundleManifest readManifest(ZipFile zip) throws IOException {
    try (InputStream in = entry(zip, MANIFEST)) {
      KnowledgeBundleManifest manifest =
          jsonMapper.readValue(in.readAllBytes(), KnowledgeBundleManifest.class);
      if (manifest.version() != KnowledgeBundleMapper.BUNDLE_VERSION) {
        throw new KnowledgeBundleFormatException("version " + manifest.version()
            + " is not supported, expected " + KnowledgeBundleMapper.BUNDLE_VERSION);
      }
      boolean complete = Stream.of(manifest.name(), manifest.scope(), manifest.sources(),
          manifest.chunking(), manifest.embedding()).allMatch(Objects::nonNull);
      if (!complete || manifest.embedding().dimensions() <= 0) {
        throw new KnowledgeBundleFormatException(MANIFEST + " is incomplete");
      }
      return manifest;
    }
  }

  private List<KnowledgeBundleLine> readLines(ZipFile zip, KnowledgeBundleManifest manifest)
      throws IOException {
    Set<String> sources = manifest.sources().stream()
        .map(KnowledgeBundleManifest.Source::name)
        .filter(name -> name != null && !name.isBlank())
        .collect(Collectors.toSet());
    List<KnowledgeBundleLine> lines = new ArrayList<>();
    try (BufferedReader reader = new BufferedReader(
        new InputStreamReader(entry(zip, CHUNKS), StandardCharsets.UTF_8))) {
      for (String text = reader.readLine(); text != null; text = reader.readLine()) {
        KnowledgeBundleLine line = jsonMapper.readValue(text, KnowledgeBundleLine.class);
        if (!isComplete(line, sources)) {
          throw new KnowledgeBundleFormatException(
              "line " + (lines.size() + 1) + " of " + CHUNKS + " is incomplete");
        }
        lines.add(line);
      }
    }
    if (lines.size() != manifest.chunks()) {
      throw new KnowledgeBundleFormatException(CHUNKS + " has " + lines.size()
          + " lines, the manifest says " + manifest.chunks());
    }
    return lines;
  }

  /** A document of no source is refused too: it would vanish at the next indexing. */
  private static boolean isComplete(KnowledgeBundleLine line, Set<String> sources) {
    KnowledgeBundleLine.Metadata metadata = line.metadata();
    return metadata != null
        && Stream.of(line.id(), line.text(), metadata.sha256(), metadata.path())
            .allMatch(Objects::nonNull)
        && sources.contains(source(metadata.path()));
  }

  private static @Nullable List<float[]> readVectors(ZipFile zip,
      KnowledgeBundleManifest manifest) throws IOException {
    if (zip.getEntry(VECTORS) == null) {
      return null;
    }
    try (InputStream in = entry(zip, VECTORS)) {
      return NpyMatrix.read(in, manifest.chunks(), manifest.embedding().dimensions());
    }
  }

  private static InputStream entry(ZipFile zip, String name) throws IOException {
    ZipEntry entry = zip.getEntry(name);
    if (entry == null) {
      throw new KnowledgeBundleFormatException("no " + name);
    }
    return zip.getInputStream(entry);
  }

  /** A document path begins with the name of its source. */
  private static String source(String path) {
    int slash = path.indexOf('/');
    return slash < 0 ? path : path.substring(0, slash);
  }
}
