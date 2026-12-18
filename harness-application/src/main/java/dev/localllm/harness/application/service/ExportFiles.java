package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.port.out.AnswerFilePort;

/**
 * Chooses the file an export is written to.
 */
final class ExportFiles {

  private static final DateTimeFormatter FILE_TIMESTAMP =
      DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT).withZone(ZoneId.systemDefault());

  private ExportFiles() {
  }

  /**
   * Resolves the requested path; a blank path or a directory gets a generated name.
   *
   * @param files tells directories from files
   * @param baseDirectory directory a relative path is resolved against
   * @param path requested path; {@code null} for no file
   * @param prefix beginning of a generated name, such as {@code session}
   * @param now time for a generated name, in the local zone
   * @return absolute file path, or {@code null} when no file is requested
   */
  static @Nullable Path target(AnswerFilePort files, Path baseDirectory, @Nullable String path,
      String prefix, Instant now) {
    if (path == null) {
      return null;
    }
    Path requested = baseDirectory.resolve(path.strip()).toAbsolutePath().normalize();
    if (path.isBlank() || files.isDirectory(requested)) {
      return requested.resolve(prefix + "-" + FILE_TIMESTAMP.format(now) + ".md");
    }
    return requested;
  }
}
