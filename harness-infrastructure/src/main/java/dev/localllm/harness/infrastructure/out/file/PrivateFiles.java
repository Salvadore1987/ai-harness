package dev.localllm.harness.infrastructure.out.file;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Files of the harness home that only the user may read, such as {@code providers.json} and
 * {@code vault.json}: written atomically with owner-only permissions and changed under a lock
 * that the CLI and {@code harness serve} share.
 */
public final class PrivateFiles {

  /** Owner read and write, nothing for the group and the others. */
  public static final Set<PosixFilePermission> OWNER_ONLY = PosixFilePermissions.fromString(
      "rw-------");

  private static final boolean POSIX =
      FileSystems.getDefault().supportedFileAttributeViews().contains("posix");

  private PrivateFiles() {
  }

  /**
   * Reads a text file.
   *
   * @param file the file
   * @return its UTF-8 text, empty if the file does not exist
   * @throws UncheckedIOException if the file exists but cannot be read
   */
  public static Optional<String> read(Path file) {
    if (!Files.isRegularFile(file)) {
      return Optional.empty();
    }
    try {
      return Optional.of(Files.readString(file, StandardCharsets.UTF_8));
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file + ": " + e.getMessage(), e);
    }
  }

  /**
   * Replaces a file with the text: writes a temporary owner-only file next to it and moves it in
   * place, so that a reader sees the old or the new text, never a part of it.
   *
   * @param file the file
   * @param text its new UTF-8 text
   * @throws UncheckedIOException if the file cannot be written
   */
  public static void write(Path file, String text) {
    Path directory = file.toAbsolutePath().getParent();
    try {
      Files.createDirectories(directory);
      Path temporary = POSIX
          ? Files.createTempFile(directory, file.getFileName().toString(), ".tmp", ownerOnly())
          : Files.createTempFile(directory, file.getFileName().toString(), ".tmp");
      try {
        Files.writeString(temporary, text, StandardCharsets.UTF_8);
        Files.move(temporary, file,
            StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } finally {
        Files.deleteIfExists(temporary);
      }
      if (POSIX) {
        Files.setPosixFilePermissions(file, OWNER_ONLY);
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot write " + file + ": " + e.getMessage(), e);
    }
  }

  /**
   * Hashes the content of a file, to tell later that the file was changed.
   *
   * @param content its bytes
   * @return SHA-256 in hexadecimal digits
   */
  public static String revision(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is missing in the JDK", e);
    }
  }

  /**
   * Runs an action while holding the lock file of a file; other processes of the harness wait.
   * Threads of one process must also synchronize on their own: the lock belongs to the process.
   *
   * @param file the file to guard; the lock is {@code <file>.lock} next to it
   * @param action what to do
   * @param <T> result type
   * @return the result of the action
   * @throws UncheckedIOException if the lock cannot be taken
   */
  public static <T> T locked(Path file, Supplier<T> action) {
    Path lockFile = file.resolveSibling(file.getFileName() + ".lock");
    try {
      Files.createDirectories(lockFile.toAbsolutePath().getParent());
      try (FileChannel channel = FileChannel.open(lockFile,
          StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
        FileLock lock = channel.lock();
        try {
          return action.get();
        } finally {
          lock.release();
        }
      }
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot lock " + lockFile + ": " + e.getMessage(), e);
    }
  }

  private static FileAttribute<Set<PosixFilePermission>> ownerOnly() {
    return PosixFilePermissions.asFileAttribute(OWNER_ONLY);
  }
}
