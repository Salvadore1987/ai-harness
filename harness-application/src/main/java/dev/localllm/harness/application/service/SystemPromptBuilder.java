package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.InstructionFile;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.InstructionSource;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PromptContext;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.PromptSection;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SkillDescriptor;
import dev.localllm.harness.application.model.SystemPrompt;
import dev.localllm.harness.application.port.out.InstructionsPort;

/**
 * Builds the system message of every turn: the base prompt of the mode, then the rules of the
 * {@code INIT.md} files, then the list of skills when the model can load them, then the long-term
 * memory when the session uses it, then the compaction summary.
 *
 * <p>The message is rebuilt on every turn and never stored, so a changed rules file applies from
 * the next turn. Empty sections are left out: in chat mode without rules the request is the
 * stored history unchanged. The rules of all files together are cut to
 * {@link PromptPolicy#instructionsMaxChars()}, the global file first; the memory to
 * {@link PromptPolicy#memoryMaxChars()}, keeping the most recently changed entries; the skills to
 * {@link PromptPolicy#skillsMaxChars()}, in the order of their names.
 */
public class SystemPromptBuilder {

  /** Base prompt of the agent mode, followed by the working directory. */
  static final String AGENT_PROMPT = """
      You are a coding assistant working in a terminal on the user's machine.
      Use the tools to read and change files, run commands and fetch web pages instead of \
      guessing. Prefer edit_file over write_file for changes to existing files. Relative paths \
      are resolved against the working directory. When the user asks to save a text you have \
      already written in this conversation, call save_answer: it copies the stored text \
      exactly. Never retype such a text with write_file. Answer without \
      a tool call as soon as you have enough information. Answer in the language of the user.
      Working directory:\s""";
  private static final String INSTRUCTIONS_HEADER = """
      # Rules from INIT.md
      The user wrote these rules for this work. Follow them.""";
  private static final String SKILLS_HEADER = """
      # Skills
      Skills are instructions for particular tasks. When a request matches the description of \
      a skill, call skill with its name before you start and follow the instructions it \
      returns. Do not load a skill that does not match.""";
  private static final String MEMORY_HEADER = """
      # Memory
      Facts saved in earlier conversations with this user. Use them when they are relevant. \
      The rules from INIT.md take precedence over memory.""";
  private static final String MEMORY_TOOLS_HINT = """
      When the user asks you to remember something, call memory_save before you answer; a \
      reply alone does not save anything. Also call it when the user states a lasting \
      preference or a fact about themselves or their work that will matter in later \
      conversations; use scope "project" for facts of this project only. Do not save \
      secrets, passwords, tokens, the content of this conversation or what is listed \
      already. Call memory_forget with the id in brackets when \
      an entry is wrong or the user asks to forget it.""";
  private static final String NO_ENTRIES = "No entries yet.";
  private static final String SUMMARY_HEADER = "\n\nSummary of the earlier conversation:\n";
  private static final Comparator<MemoryEntry> NEWEST_FIRST = Comparator
      .comparing(MemoryEntry::updatedAt).thenComparing(MemoryEntry::createdAt).reversed();

  private final InstructionsPort instructionsPort;
  private final MemoryCatalog memoryCatalog;
  private final SkillCatalog skillCatalog;
  private final PromptPolicy policy;

  /**
   * Creates the builder.
   *
   * @param instructionsPort reads the rules files
   * @param memoryCatalog selects the memory a session sees
   * @param skillCatalog lists the skills a session sees
   * @param policy limits of the sections
   */
  public SystemPromptBuilder(InstructionsPort instructionsPort, MemoryCatalog memoryCatalog,
      SkillCatalog skillCatalog, PromptPolicy policy) {
    this.instructionsPort = instructionsPort;
    this.memoryCatalog = memoryCatalog;
    this.skillCatalog = skillCatalog;
    this.policy = policy;
  }

  /**
   * Builds the system prompt without the compaction summary: the base prompt of the mode, the
   * rules, the skills, then the memory.
   *
   * @param context mode, directory and memory switch of the turn
   * @return prompt sections and the rules files used
   */
  public SystemPrompt build(PromptContext context) {
    Path workingDirectory = context.workingDirectory();
    List<PromptSection> sections = new ArrayList<>();
    if (context.mode() == PromptMode.AGENT) {
      sections.add(new PromptSection(PromptSectionKind.BASE, AGENT_PROMPT + workingDirectory));
    }
    List<InstructionFile> files = new ArrayList<>();
    StringBuilder rules = new StringBuilder(INSTRUCTIONS_HEADER);
    int remaining = policy.instructionsMaxChars();
    for (InstructionSource source : instructionsPort.load(workingDirectory)) {
      String content = source.content().strip();
      boolean truncated = content.length() > remaining;
      rules.append("\n\n## ").append(title(source)).append('\n')
          .append(truncated ? content.substring(0, Math.max(remaining, 0)) : content);
      if (truncated) {
        rules.append(String.format(Locale.ROOT,
            "\n[Truncated: %d more characters did not fit the limit of the rules.]",
            content.length() - remaining));
      }
      remaining = Math.max(remaining - content.length(), 0);
      files.add(new InstructionFile(source.scope(), source.path(), content.length(), truncated));
    }
    if (!files.isEmpty()) {
      sections.add(new PromptSection(PromptSectionKind.INSTRUCTIONS, rules.toString()));
    }
    if (context.skillTool()) {
      skills(workingDirectory).ifPresent(sections::add);
    }
    if (context.memoryEnabled()) {
      memory(workingDirectory, context.memoryTools()).ifPresent(sections::add);
    }
    return new SystemPrompt(sections, files);
  }

  /**
   * Puts the system message in front of the stored history; a leading compaction summary is
   * merged into it.
   *
   * @param context mode, directory and memory switch of the turn
   * @param history stored history, possibly starting with the compaction summary
   * @return messages of the request, a new list the caller may extend
   */
  public List<ChatMessage> requestMessages(PromptContext context, List<ChatMessage> history) {
    String prompt = build(context).text();
    if (prompt.isEmpty()) {
      return new ArrayList<>(history);
    }
    List<ChatMessage> messages = new ArrayList<>(history.size() + 1);
    if (!history.isEmpty() && history.getFirst().role() == Role.SYSTEM) {
      messages.add(new ChatMessage(
          Role.SYSTEM, prompt + SUMMARY_HEADER + history.getFirst().content()));
      messages.addAll(history.subList(1, history.size()));
    } else {
      messages.add(new ChatMessage(Role.SYSTEM, prompt));
      messages.addAll(history);
    }
    return messages;
  }

  /**
   * The skills section: one line per skill in the order of the names, as many as fit the limit.
   */
  private Optional<PromptSection> skills(Path workingDirectory) {
    List<SkillDescriptor> skills = skillCatalog.visible(workingDirectory);
    if (skills.isEmpty()) {
      return Optional.empty();
    }
    StringBuilder text = new StringBuilder(SKILLS_HEADER).append('\n');
    int remaining = policy.skillsMaxChars();
    int omitted = 0;
    for (SkillDescriptor skill : skills) {
      String line = "- " + skill.name() + ": " + skill.description().replace('\n', ' ');
      if (line.length() + 1 <= remaining) {
        text.append('\n').append(line);
        remaining -= line.length() + 1;
      } else {
        omitted++;
      }
    }
    if (omitted > 0) {
      text.append(String.format(Locale.ROOT,
          "\n[%d more skills did not fit the limit of the list.]", omitted));
    }
    return Optional.of(new PromptSection(PromptSectionKind.SKILLS, text.toString()));
  }

  /**
   * The memory section: the entries in the order they are listed; when they do not all fit
   * the limit, the most recently changed ones are kept. With the memory tools the section says
   * what to save, and it is there even without entries.
   */
  private Optional<PromptSection> memory(Path workingDirectory, boolean tools) {
    List<MemoryEntry> entries = memoryCatalog.visible(workingDirectory);
    if (entries.isEmpty() && !tools) {
      return Optional.empty();
    }
    Set<MemoryId> kept = new HashSet<>();
    int remaining = policy.memoryMaxChars();
    for (MemoryEntry entry : entries.stream().sorted(NEWEST_FIRST).toList()) {
      int length = line(entry).length() + 1;
      if (length <= remaining) {
        kept.add(entry.id());
        remaining -= length;
      }
    }
    StringBuilder text = new StringBuilder(MEMORY_HEADER);
    if (tools) {
      text.append('\n').append(MEMORY_TOOLS_HINT);
    }
    text.append('\n');
    if (entries.isEmpty()) {
      text.append('\n').append(NO_ENTRIES);
    }
    entries.stream().filter(entry -> kept.contains(entry.id()))
        .forEach(entry -> text.append('\n').append(line(entry)));
    int omitted = entries.size() - kept.size();
    if (omitted > 0) {
      text.append(String.format(Locale.ROOT,
          "\n[%d older entries did not fit the limit of the memory.]", omitted));
    }
    return Optional.of(new PromptSection(PromptSectionKind.MEMORY, text.toString()));
  }

  private static String line(MemoryEntry entry) {
    String scope = entry.scope() == MemoryScope.GLOBAL ? "global" : "project";
    return "- [" + entry.id().shortId() + "] (" + scope + ") "
        + entry.text().replace("\n", "\n  ");
  }

  private static String title(InstructionSource source) {
    String scope = source.scope() == InstructionScope.GLOBAL ? "Global rules" : "Project rules";
    return scope + " (" + source.path() + ")";
  }
}
