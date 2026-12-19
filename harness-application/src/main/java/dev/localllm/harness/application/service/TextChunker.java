package dev.localllm.harness.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.model.ChunkingPolicy;
import dev.localllm.harness.application.model.KnowledgeChunk;

/**
 * Cuts a document into chunks: Markdown by its headings, then every part into windows of lines
 * that overlap.
 */
public class TextChunker {

  private static final Pattern HEADING = Pattern.compile("^ {0,3}#{1,6}\\s+(.*?)\\s*#*\\s*$");
  private static final Pattern FENCE = Pattern.compile("^ {0,3}(```|~~~)");

  /**
   * Cuts a document into chunks.
   *
   * @param path document path, its extension tells Markdown from other text
   * @param text document text
   * @param policy chunk size and overlap
   * @return chunks in document order; none for a blank document
   */
  public List<KnowledgeChunk> chunk(String path, String text, ChunkingPolicy policy) {
    List<Line> lines = lines(text, policy.maxChars());
    List<KnowledgeChunk> chunks = new ArrayList<>();
    if (isMarkdown(path)) {
      for (Section section : sections(lines)) {
        windows(path, section.lines(), section.title(), policy, chunks);
      }
    } else {
      windows(path, lines, null, policy, chunks);
    }
    return chunks;
  }

  private static boolean isMarkdown(String path) {
    String lower = path.toLowerCase(Locale.ROOT);
    return lower.endsWith(".md") || lower.endsWith(".markdown");
  }

  /** Splits into lines, cutting a line longer than a chunk, such as minified JSON. */
  private static List<Line> lines(String text, int maxChars) {
    List<Line> lines = new ArrayList<>();
    int number = 0;
    for (String line : text.lines().toList()) {
      number++;
      if (line.length() <= maxChars) {
        lines.add(new Line(number, line));
        continue;
      }
      for (int start = 0; start < line.length(); start += maxChars) {
        lines.add(new Line(number, line.substring(start, Math.min(line.length(),
            start + maxChars))));
      }
    }
    return lines;
  }

  /** Splits Markdown at headings outside fenced code; text before the first heading has none. */
  private static List<Section> sections(List<Line> lines) {
    List<Section> sections = new ArrayList<>();
    List<Line> current = new ArrayList<>();
    @Nullable String title = null;
    boolean fenced = false;
    for (Line line : lines) {
      if (FENCE.matcher(line.text()).find()) {
        fenced = !fenced;
      }
      Matcher heading = HEADING.matcher(line.text());
      if (!fenced && heading.matches()) {
        sections.add(new Section(title, current));
        current = new ArrayList<>();
        title = heading.group(1);
      }
      current.add(line);
    }
    sections.add(new Section(title, current));
    return sections;
  }

  private static void windows(String path, List<Line> lines, @Nullable String title,
      ChunkingPolicy policy, List<KnowledgeChunk> chunks) {
    int start = 0;
    while (start < lines.size()) {
      int end = start;
      int size = lines.get(start).text().length();
      while (end + 1 < lines.size()
          && size + 1 + lines.get(end + 1).text().length() <= policy.maxChars()) {
        end++;
        size += 1 + lines.get(end).text().length();
      }
      add(path, lines.subList(start, end + 1), title, chunks);
      if (end + 1 == lines.size()) {
        return;
      }
      start = Math.max(start + 1, overlapStart(lines, end, policy.overlapChars()));
    }
  }

  /** First line of the next window: the trailing lines of this one that fit the overlap. */
  private static int overlapStart(List<Line> lines, int end, int overlapChars) {
    int next = end + 1;
    int size = 0;
    while (next > 0 && size + lines.get(next - 1).text().length() + 1 <= overlapChars) {
      next--;
      size += lines.get(next).text().length() + 1;
    }
    return next;
  }

  private static void add(String path, List<Line> lines, @Nullable String title,
      List<KnowledgeChunk> chunks) {
    StringBuilder text = new StringBuilder();
    for (Line line : lines) {
      if (!text.isEmpty()) {
        text.append('\n');
      }
      text.append(line.text());
    }
    if (!text.toString().isBlank()) {
      chunks.add(new KnowledgeChunk(path, text.toString(), lines.getFirst().number(),
          lines.getLast().number(), title));
    }
  }

  private record Line(int number, String text) {
  }

  private record Section(@Nullable String title, List<Line> lines) {
  }
}
