package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.query.SearchKnowledgeCriteria;
import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.exception.HarnessException;
import dev.localllm.harness.application.exception.SkillNotFoundException;
import dev.localllm.harness.application.model.AgentMemory;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.InstructionFile;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.InstructionSource;
import dev.localllm.harness.application.model.KnowledgeCollection;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PromptContext;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.PromptSection;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.Skill;
import dev.localllm.harness.application.model.SkillDescriptor;
import dev.localllm.harness.application.model.SystemPrompt;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;
import dev.localllm.harness.application.port.out.InstructionsPort;

/**
 * Builds the system message of every turn: the base prompt of the mode, then the role and the
 * skills of an agent, then the rules of the {@code INIT.md} files, then the list of skills when
 * the model can load them, then the long-term memory when the session uses it, then the knowledge
 * base: its collections for a model that can search them, or the fragments found for the question;
 * then the compaction summary.
 *
 * <p>The message is rebuilt on every turn and never stored, so a changed rules file applies from
 * the next turn. Empty sections are left out: in chat mode without rules the request is the
 * stored history unchanged. The rules of all files together are cut to
 * {@link PromptPolicy#instructionsMaxChars()}, the global file first; the memory to
 * {@link PromptPolicy#memoryMaxChars()}, up to half of it for the entries closest to the
 * question, then the most recently changed ones; the skills to
 * {@link PromptPolicy#skillsMaxChars()}, in the order of their names; the found fragments
 * to {@link PromptPolicy#knowledgeMaxChars()}, the closest first.
 */
public class SystemPromptBuilder {

  /** Base prompt of the agent mode, followed by {@link #AGENT_PROMPT_END}. */
  private static final String AGENT_PROMPT = """
      You are a coding assistant working in a terminal on the user's machine.
      Use the tools to read and change files, run commands and fetch web pages instead of \
      guessing. Prefer edit_file over write_file for changes to existing files. Relative paths \
      are resolved against the working directory.\s""";
  private static final String SAVE_ANSWER_HINT = """
      When the user asks to save a text you have \
      already written in this conversation, call save_answer: it copies the stored text \
      exactly. Never retype such a text with write_file.\s""";
  /** End of the base prompt, followed by the working directory. */
  private static final String AGENT_PROMPT_END = """
      Answer without \
      a tool call as soon as you have enough information. Answer in the language of the user.
      Working directory:\s""";
  private static final String PLAN_HINT = """


      # Plan mode
      The session is in plan mode: only read. Changes and commands are refused until the user \
      approves a plan. When the user asks for a change, study the project with the reading \
      tools, then call present_plan with the complete plan. Never write the plan as your \
      answer: the user can approve it only through present_plan. After the approval carry out \
      the plan in the same turn. Answer a question that needs no change directly.""";
  private static final String AGENT_PLAN_HINT = """


      # Plan mode
      You work in plan mode: only read. Changes and commands are refused. Study the project \
      with the reading tools and write your complete result as the answer. When the task asks \
      for a change, describe in the answer what to change.""";
  private static final String AGENT_HEADER = """
      # Role
      You work as an agent with this role. Follow it.""";
  private static final String AGENT_SKILLS_HEADER = """
      # Skills of the role
      The full instructions of these skills are loaded already. Follow them when they apply; \
      do not call skill for them.""";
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
  private static final String AGENT_MEMORY_HEADER = """
      # Memory
      Facts you saved in earlier tasks as this agent. Use them when they are relevant. The \
      rules from INIT.md take precedence over memory.""";
  private static final String AGENT_MEMORY_TOOLS_HINT = """
      This memory is yours alone: nobody else reads it. When the task asks you to remember \
      something, call memory_save before you answer; a reply alone does not save anything. \
      Also call it for a lasting fact that will help you in later tasks. Leave out scope: it \
      has no effect for you. Do not save secrets, passwords, tokens, the content of this task \
      or what is listed already. Call memory_forget with the id in brackets when an entry is \
      wrong or outdated.""";
  private static final String NO_ENTRIES = "No entries yet.";
  private static final String KNOWLEDGE_TOOL_HEADER = """
      # Knowledge
      Documents and saved conversations of the user are indexed in the collections below. \
      When a question may concern them, call knowledge_search before you answer and name the \
      sources you used. Collections:\s""";
  private static final String KNOWLEDGE_HITS_HEADER = """
      # Knowledge
      Fragments of the user's documents found for this question. Use the relevant ones and \
      name their sources; ignore the others.""";
  private static final String KNOWLEDGE_FAILED = """
      # Knowledge
      The knowledge base could not be searched for this question. Tell the user why:\s""";
  private static final String SUMMARY_HEADER = "\n\nSummary of the earlier conversation:\n";
  private static final Comparator<MemoryEntry> NEWEST_FIRST = Comparator
      .comparing(MemoryEntry::updatedAt).thenComparing(MemoryEntry::createdAt).reversed();

  private final InstructionsPort instructionsPort;
  private final MemoryCatalog memoryCatalog;
  private final SkillCatalog skillCatalog;
  private final KnowledgeCatalog knowledgeCatalog;
  private final SearchKnowledgeQuery searchKnowledgeQuery;
  private final PromptPolicy policy;

  /**
   * Creates the builder.
   *
   * @param instructionsPort reads the rules files
   * @param memoryCatalog selects the memory a session sees
   * @param skillCatalog lists the skills a session sees
   * @param knowledgeCatalog lists the knowledge collections a session searches
   * @param searchKnowledgeQuery finds the fragments for a model without tools
   * @param policy limits of the sections
   */
  public SystemPromptBuilder(InstructionsPort instructionsPort, MemoryCatalog memoryCatalog,
      SkillCatalog skillCatalog, KnowledgeCatalog knowledgeCatalog,
      SearchKnowledgeQuery searchKnowledgeQuery, PromptPolicy policy) {
    this.instructionsPort = instructionsPort;
    this.memoryCatalog = memoryCatalog;
    this.skillCatalog = skillCatalog;
    this.knowledgeCatalog = knowledgeCatalog;
    this.searchKnowledgeQuery = searchKnowledgeQuery;
    this.policy = policy;
  }

  /**
   * Builds the system prompt without the compaction summary: the base prompt of the mode, the
   * role and the skills of an agent, the rules, the skills, the memory, then the knowledge base.
   *
   * @param context mode, directory and switches of the turn
   * @return prompt sections and the rules files used
   */
  public SystemPrompt build(PromptContext context) {
    Path workingDirectory = context.workingDirectory();
    List<PromptSection> sections = new ArrayList<>();
    if (context.mode() == PromptMode.AGENT) {
      sections.add(new PromptSection(PromptSectionKind.BASE, agentPrompt(context)));
    }
    agent(context.profile(), workingDirectory, sections);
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
      memory(context).ifPresent(sections::add);
    }
    knowledge(context).ifPresent(sections::add);
    return new SystemPrompt(sections, files);
  }

  /**
   * Tells whether an agent works with its own memory in a directory. Without a project there is
   * no project memory, as in the chat.
   *
   * @param profile what the turn works with
   * @param workingDirectory directory of the session
   * @return whether the turn gets the memory section and the memory tools
   */
  boolean hasOwnMemory(@Nullable AgentProfile profile, Path workingDirectory) {
    AgentMemory own = ownMemory(profile);
    return own != null && (own.scope() == MemoryScope.GLOBAL
        || memoryCatalog.project(workingDirectory).isPresent());
  }

  private static @Nullable AgentMemory ownMemory(@Nullable AgentProfile profile) {
    return profile == null ? null : profile.ownMemory();
  }

  private static String agentPrompt(PromptContext context) {
    return AGENT_PROMPT + (context.saveAnswerTool() ? SAVE_ANSWER_HINT : "") + AGENT_PROMPT_END
        + context.workingDirectory() + (context.planTool() ? PLAN_HINT : "")
        + (context.agentPlanning() ? AGENT_PLAN_HINT : "");
  }

  /** Adds the role of an agent and the full text of its skills. */
  private void agent(@Nullable AgentProfile profile, Path workingDirectory,
      List<PromptSection> sections) {
    if (profile == null) {
      return;
    }
    String role = profile.role();
    if (role != null && !role.isBlank()) {
      sections.add(new PromptSection(
          PromptSectionKind.AGENT, AGENT_HEADER + "\n\n" + role.strip()));
    }
    StringBuilder text = new StringBuilder();
    for (String name : profile.skills()) {
      agentSkill(name, workingDirectory).ifPresent(text::append);
    }
    if (!text.isEmpty()) {
      sections.add(new PromptSection(
          PromptSectionKind.AGENT_SKILLS, AGENT_SKILLS_HEADER + text));
    }
  }

  /** Text of a skill; empty if it was removed after the agent was saved. */
  private Optional<String> agentSkill(String name, Path workingDirectory) {
    Skill skill;
    try {
      skill = skillCatalog.load(workingDirectory, name);
    } catch (SkillNotFoundException e) {
      return Optional.empty();
    }
    StringBuilder text = new StringBuilder("\n\n## ").append(skill.descriptor().name())
        .append(", folder ").append(skill.descriptor().directory())
        .append('\n').append(skill.body().strip());
    if (!skill.files().isEmpty()) {
      text.append("\n\nOther files of the skill folder:");
      skill.files().forEach(file -> text.append("\n- ").append(file));
    }
    return Optional.of(text.toString());
  }

  /**
   * Puts the system message in front of the stored history; a leading compaction summary is
   * merged into it.
   *
   * @param context mode, directory and switches of the turn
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
   * the limit, {@link #fitting} picks them. With the memory tools the section says what to save,
   * and it is there even without entries.
   */
  private Optional<PromptSection> memory(PromptContext context) {
    boolean tools = context.memoryTools();
    AgentMemory own = ownMemory(context.profile());
    List<MemoryEntry> entries = own == null ? memoryCatalog.visible(context.workingDirectory())
        : memoryCatalog.ofAgent(own, context.workingDirectory());
    if (entries.isEmpty() && !tools) {
      return Optional.empty();
    }
    Set<MemoryId> kept = fitting(entries, context.memoryQuery());
    StringBuilder text = new StringBuilder(memoryIntroduction(own != null, tools));
    text.append('\n');
    if (entries.isEmpty()) {
      text.append('\n').append(NO_ENTRIES);
    }
    entries.stream().filter(entry -> kept.contains(entry.id()))
        .forEach(entry -> text.append('\n').append(line(entry)));
    int omitted = entries.size() - kept.size();
    if (omitted > 0) {
      text.append(String.format(Locale.ROOT,
          "\n[%d more entries did not fit the limit of the memory.]", omitted));
    }
    return Optional.of(new PromptSection(PromptSectionKind.MEMORY, text.toString()));
  }

  private static String memoryIntroduction(boolean agent, boolean tools) {
    String header = agent ? AGENT_MEMORY_HEADER : MEMORY_HEADER;
    String hint = agent ? AGENT_MEMORY_TOOLS_HINT : MEMORY_TOOLS_HINT;
    return tools ? header + '\n' + hint : header;
  }

  /**
   * Picks the entries of the section. Over the limit, those closest to the question take up to
   * half of it: the rest is for the newest, as a standing preference resembles no question.
   */
  private Set<MemoryId> fitting(List<MemoryEntry> entries, @Nullable String question) {
    int limit = policy.memoryMaxChars();
    Set<MemoryId> kept = new HashSet<>();
    int used = 0;
    if (question != null && entries.stream().mapToInt(SystemPromptBuilder::length).sum() > limit) {
      used = keep(memoryCatalog.closest(entries, question), kept, 0, limit / 2);
    }
    keep(entries.stream().sorted(NEWEST_FIRST).toList(), kept, used, limit);
    return kept;
  }

  /** Adds the entries that fit, in order, and returns the characters used. */
  private static int keep(List<MemoryEntry> entries, Set<MemoryId> kept, int used, int limit) {
    int total = used;
    for (MemoryEntry entry : entries) {
      int length = length(entry);
      if (total + length <= limit && kept.add(entry.id())) {
        total += length;
      }
    }
    return total;
  }

  private static int length(MemoryEntry entry) {
    return line(entry).length() + 1;
  }

  private Optional<PromptSection> knowledge(PromptContext context) {
    if (context.knowledgeTool()) {
      return collections(context.workingDirectory());
    }
    String query = context.knowledgeQuery();
    return query == null ? Optional.empty() : fragments(context.workingDirectory(), query);
  }

  /** The knowledge section of a model with {@code knowledge_search}: what it can search. */
  private Optional<PromptSection> collections(Path workingDirectory) {
    List<KnowledgeCollection> collections = knowledgeCatalog.searchable(workingDirectory);
    if (collections.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(new PromptSection(PromptSectionKind.KNOWLEDGE, KNOWLEDGE_TOOL_HEADER
        + collections.stream().map(KnowledgeCollection::name).distinct()
            .collect(Collectors.joining(", "))));
  }

  /**
   * The knowledge section of a model without tools: the closest fragments that fit the limit. A
   * failed search does not fail the turn; the section then holds the reason.
   */
  private Optional<PromptSection> fragments(Path workingDirectory, String query) {
    List<KnowledgeHitResult> hits;
    try {
      hits = searchKnowledgeQuery.execute(
          new SearchKnowledgeCriteria(workingDirectory, query, null, null));
    } catch (HarnessException e) {
      return Optional.of(
          new PromptSection(PromptSectionKind.KNOWLEDGE, KNOWLEDGE_FAILED + e.getMessage()));
    }
    StringBuilder text = new StringBuilder();
    for (KnowledgeHitResult hit : hits) {
      String fragment = "\n\n## " + hit.collection() + ": " + hit.source() + ", lines "
          + hit.startLine() + "-" + hit.endLine() + "\n" + hit.text();
      if (text.length() + fragment.length() > policy.knowledgeMaxChars()) {
        break;
      }
      text.append(fragment);
    }
    return text.isEmpty() ? Optional.empty() : Optional.of(
        new PromptSection(PromptSectionKind.KNOWLEDGE, KNOWLEDGE_HITS_HEADER + text));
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
