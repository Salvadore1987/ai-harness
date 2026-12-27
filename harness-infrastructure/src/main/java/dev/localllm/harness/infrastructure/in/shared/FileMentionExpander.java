package dev.localllm.harness.infrastructure.in.shared;

import java.io.IOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Appends files to the user message: the ones mentioned as {@code @path} and the ones the user
 * chose in a dialog.
 *
 * <p>Only regular text files are attached, each at most {@value #MAX_FILE_BYTES} bytes; a
 * mentioned one must be inside the working directory. The mention itself stays in the text so the
 * model knows what the user referred to; problems are reported back instead of failing the turn.
 */
@Component
public class FileMentionExpander {

  static final int MAX_FILE_BYTES = 256 * 1024;

  private static final String BLOCK_START = "\n\n<file path=\"";
  private static final Pattern MENTION = Pattern.compile("(?<![\\w@])@([^\\s@]+)");

  /**
   * Expanded message and the mentions that could not be attached.
   *
   * @param text message with the attached files
   * @param problems one human-readable line per skipped mention
   */
  public record Expansion(String text, List<String> problems) {
  }

  /**
   * What the user typed: the message without the files already attached to it. A message sent
   * again from the history carries them.
   *
   * @param text user message
   * @return text before the first attached file
   */
  public static String typed(String text) {
    int start = text.indexOf(BLOCK_START);
    return start < 0 ? text : text.substring(0, start);
  }

  /**
   * Attaches the files chosen by the user, wherever they are. The model sees only their names.
   *
   * @param text user message
   * @param files absolute paths
   * @return message with the files and problems
   */
  public Expansion attach(String text, List<Path> files) {
    StringBuilder expanded = new StringBuilder(text);
    List<String> problems = new ArrayList<>();
    for (Path file : files) {
      String name = file.getFileName() == null ? file.toString() : file.getFileName().toString();
      String problem = append(expanded, file, name.replace('"', '\''));
      if (problem != null) {
        problems.add(name + ": " + problem);
      }
    }
    return new Expansion(expanded.toString(), problems);
  }

  /**
   * Attaches the mentioned files. Files already attached to the message are neither searched for
   * mentions nor attached again.
   *
   * @param text user message
   * @param workingDirectory directory mentions are resolved against
   * @return expanded message and problems
   */
  public Expansion expand(String text, Path workingDirectory) {
    Set<String> mentions = new LinkedHashSet<>();
    Matcher matcher = MENTION.matcher(typed(text));
    while (matcher.find()) {
      mentions.add(matcher.group(1));
    }
    if (mentions.isEmpty()) {
      return new Expansion(text, List.of());
    }
    StringBuilder expanded = new StringBuilder(text);
    List<String> problems = new ArrayList<>();
    Path root = workingDirectory.toAbsolutePath().normalize();
    for (String mention : mentions) {
      Path file = root.resolve(mention).normalize();
      if (!file.startsWith(root)) {
        problems.add("@" + mention + ": файл вне рабочей директории " + root);
        continue;
      }
      String path = root.relativize(file).toString();
      if (text.contains(BLOCK_START + path + "\">\n")) {
        continue;
      }
      String problem = append(expanded, file, path);
      if (problem != null) {
        problems.add("@" + mention + ": " + problem);
      }
    }
    return new Expansion(expanded.toString(), problems);
  }

  /** Appends the file as a block, or tells why it cannot be attached. */
  private static @Nullable String append(StringBuilder message, Path file, String path) {
    String problem = check(file);
    if (problem != null) {
      return problem;
    }
    try {
      String content = Files.readString(file, StandardCharsets.UTF_8);
      message.append(BLOCK_START).append(path).append("\">\n").append(content);
      if (!content.endsWith("\n")) {
        message.append('\n');
      }
      message.append("</file>");
      return null;
    } catch (MalformedInputException e) {
      return "не текстовый файл (не UTF-8)";
    } catch (IOException e) {
      return "не удалось прочитать (" + e.getMessage() + ")";
    }
  }

  private static @Nullable String check(Path file) {
    if (!Files.isRegularFile(file)) {
      return "файл не найден";
    }
    try {
      if (Files.size(file) > MAX_FILE_BYTES) {
        return "файл больше " + MAX_FILE_BYTES / 1024 + " КБ";
      }
    } catch (IOException e) {
      return "не удалось прочитать размер (" + e.getMessage() + ")";
    }
    return null;
  }
}
