package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.exception.ExportFileExistsException;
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
    return target(files, baseDirectory, path,
        prefix + "-" + FILE_TIMESTAMP.format(now) + ".md");
  }

  /**
   * Writes a document whose file has a fixed name by default.
   *
   * @param files writes the file
   * @param baseDirectory directory a relative path is resolved against
   * @param path requested path; {@code null} for no file, blank or a directory for the default name
   * @param defaultName default file name
   * @param overwrite whether an existing file is replaced
   * @param text the document
   * @return the written file, {@code null} when no file is requested
   * @throws ExportFileExistsException if the file exists and is not to be replaced
   */
  static @Nullable Path write(AnswerFilePort files, Path baseDirectory, @Nullable String path,
      String defaultName, boolean overwrite, String text) {
    Path file = target(files, baseDirectory, path, defaultName);
    if (file == null) {
      return null;
    }
    if (!overwrite && files.exists(file)) {
      throw new ExportFileExistsException(file.toString());
    }
    files.write(file, text);
    return file;
  }

  private static @Nullable Path target(AnswerFilePort files, Path baseDirectory,
      @Nullable String path, String defaultName) {
    if (path == null) {
      return null;
    }
    Path requested = baseDirectory.resolve(path.strip()).toAbsolutePath().normalize();
    if (path.isBlank() || files.isDirectory(requested)) {
      return requested.resolve(defaultName);
    }
    return requested;
  }
}
