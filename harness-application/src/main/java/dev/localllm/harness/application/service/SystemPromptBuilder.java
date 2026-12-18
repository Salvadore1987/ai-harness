package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.InstructionFile;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.InstructionSource;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.PromptSection;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SystemPrompt;
import dev.localllm.harness.application.port.out.InstructionsPort;

/**
 * Builds the system message of every turn: the base prompt of the mode, then the rules of the
 * {@code INIT.md} files, then the compaction summary.
 *
 * <p>The message is rebuilt on every turn and never stored, so a changed rules file applies from
 * the next turn. Empty sections are left out: in chat mode without rules the request is the
 * stored history unchanged. The rules of all files together are cut to
 * {@link PromptPolicy#instructionsMaxChars()}, the global file first.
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
  private static final String SUMMARY_HEADER = "\n\nSummary of the earlier conversation:\n";

  private final InstructionsPort instructionsPort;
  private final PromptPolicy policy;

  /**
   * Creates the builder.
   *
   * @param instructionsPort reads the rules files
   * @param policy limits of the sections
   */
  public SystemPromptBuilder(InstructionsPort instructionsPort, PromptPolicy policy) {
    this.instructionsPort = instructionsPort;
    this.policy = policy;
  }

  /**
   * Builds the system prompt without the compaction summary.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session
   * @return prompt sections and the rules files used
   */
  public SystemPrompt build(PromptMode mode, Path workingDirectory) {
    List<PromptSection> sections = new ArrayList<>();
    if (mode == PromptMode.AGENT) {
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
    return new SystemPrompt(sections, files);
  }

  /**
   * Puts the system message in front of the stored history; a leading compaction summary is
   * merged into it.
   *
   * @param mode mode of the turn
   * @param workingDirectory directory of the session
   * @param history stored history, possibly starting with the compaction summary
   * @return messages of the request, a new list the caller may extend
   */
  public List<ChatMessage> requestMessages(
      PromptMode mode, Path workingDirectory, List<ChatMessage> history) {
    String prompt = build(mode, workingDirectory).text();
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

  private static String title(InstructionSource source) {
    String scope = source.scope() == InstructionScope.GLOBAL ? "Global rules" : "Project rules";
    return scope + " (" + source.path() + ")";
  }
}
