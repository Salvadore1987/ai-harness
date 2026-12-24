package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.localllm.harness.application.dto.result.KnowledgeHitResult;
import dev.localllm.harness.application.exception.EmbeddingModelMismatchException;
import dev.localllm.harness.application.fixture.FakeEmbeddingPort;
import dev.localllm.harness.application.fixture.FakeInstructionsPort;
import dev.localllm.harness.application.fixture.FakeProjectDirectoryPort;
import dev.localllm.harness.application.fixture.InMemoryKnowledgeCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryMemoryPort;
import dev.localllm.harness.application.fixture.InMemorySkillCatalogPort;
import dev.localllm.harness.application.fixture.InMemoryVectorIndexPort;
import dev.localllm.harness.application.model.AgentName;
import dev.localllm.harness.application.model.AgentProfile;
import dev.localllm.harness.application.model.ChatMessage;
import dev.localllm.harness.application.model.InstructionFile;
import dev.localllm.harness.application.model.InstructionScope;
import dev.localllm.harness.application.model.MemoryEntry;
import dev.localllm.harness.application.model.MemoryId;
import dev.localllm.harness.application.model.MemoryScope;
import dev.localllm.harness.application.model.PermissionMode;
import dev.localllm.harness.application.model.PromptContext;
import dev.localllm.harness.application.model.PromptMode;
import dev.localllm.harness.application.model.PromptPolicy;
import dev.localllm.harness.application.model.PromptSection;
import dev.localllm.harness.application.model.PromptSectionKind;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.Role;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SystemPrompt;
import dev.localllm.harness.application.model.ToolSource;
import dev.localllm.harness.application.model.ToolSpec;
import dev.localllm.harness.application.model.ToolTurn;
import dev.localllm.harness.application.port.in.SearchKnowledgeQuery;

import static org.assertj.core.api.Assertions.assertThat;

class SystemPromptBuilderTest {

  private static final Path CWD = Path.of("/work/project");
  private static final Path GLOBAL = Path.of("/harness/INIT.md");
  private static final ChatMessage QUESTION = new ChatMessage(Role.USER, "Вопрос");
  private static final Path OTHER = Path.of("/work/other");
  private static final Instant NOW = Instant.parse("2026-12-18T10:00:00Z");
  private static final ChatMessage SUMMARY = new ChatMessage(Role.SYSTEM, "Сводка");

  private final FakeInstructionsPort instructions = new FakeInstructionsPort();
  private final InMemoryMemoryPort memory = new InMemoryMemoryPort();
  private final FakeEmbeddingPort embeddings = new FakeEmbeddingPort();
  private final MemoryCatalog memoryCatalog = new MemoryCatalog(memory,
      new FakeProjectDirectoryPort(),
      new MemoryVectors(memory, new InMemoryVectorIndexPort(), embeddings));
  private final InMemorySkillCatalogPort skills = new InMemorySkillCatalogPort();

  @Test
  void build_AgentWithoutRules_HasOnlyBaseWithWorkingDirectory() {
    // Act
    SystemPrompt prompt = builder(8000).build(context(PromptMode.AGENT));

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind)
        .containsExactly(PromptSectionKind.BASE);
    assertThat(prompt.text()).startsWith("You are a coding assistant")
        .endsWith("Working directory: " + CWD);
    assertThat(prompt.instructions()).isEmpty();
  }

  @Test
  void build_WithAndWithoutSaveAnswer_DiffersOnlyInItsHint() {
    // Act
    String chat = builder(8000).build(new PromptContext(
        PromptMode.AGENT, CWD, false, false, false, false, false, null, null)).text();
    String node = builder(8000).build(new PromptContext(
        PromptMode.AGENT, CWD, false, false, false, false, false, false, null, null, null,
        false)).text();

    // Assert
    assertThat(chat).contains("the working directory. When the user asks to save a text",
        "with write_file. Answer without a tool call");
    assertThat(node).contains("the working directory. Answer without a tool call")
        .doesNotContain("save_answer");
  }

  @Test
  void build_PlanTool_ExplainsThePlanMode() {
    // Act
    SystemPrompt prompt = builder(8000).build(new PromptContext(
        PromptMode.AGENT, CWD, false, false, false, false, true, null, null));

    // Assert
    assertThat(prompt.text()).contains("Working directory: " + CWD + "\n\n# Plan mode\n",
        "call present_plan");
  }

  @Test
  void build_GlobalAndProjectRules_PutsGlobalFirstUnderOneHeader() {
    // Arrange
    instructions.withGlobal("Отвечай кратко.").withProject(CWD, "  Тесты: ./gradlew test\n");

    // Act
    SystemPrompt prompt = builder(8000).build(context(PromptMode.AGENT));

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind)
        .containsExactly(PromptSectionKind.BASE, PromptSectionKind.INSTRUCTIONS);
    assertThat(prompt.sections().get(1).text()).isEqualTo("""
        # Rules from INIT.md
        The user wrote these rules for this work. Follow them.

        ## Global rules (/harness/INIT.md)
        Отвечай кратко.

        ## Project rules (/work/project/INIT.md)
        Тесты: ./gradlew test""");
    assertThat(prompt.instructions()).containsExactly(
        new InstructionFile(InstructionScope.GLOBAL, GLOBAL, 15, false),
        new InstructionFile(InstructionScope.PROJECT, CWD.resolve("INIT.md"), 21, false));
  }

  @Test
  void build_RulesOverLimit_CutsLaterFileAndSaysHowMuchIsMissing() {
    // Arrange
    instructions.withGlobal("g".repeat(6)).withProject(CWD, "p".repeat(10));

    // Act
    SystemPrompt prompt = builder(10).build(context(PromptMode.CHAT));

    // Assert
    assertThat(prompt.text()).contains("g".repeat(6) + "\n\n## Project rules")
        .contains("\n" + "p".repeat(4) + "\n[Truncated: 6 more characters")
        .doesNotContain("p".repeat(5));
    assertThat(prompt.instructions()).extracting(InstructionFile::truncated)
        .containsExactly(false, true);
  }

  @Test
  void requestMessages_ChatWithoutRules_IsHistoryUnchanged() {
    // Arrange
    List<ChatMessage> history = List.of(SUMMARY, QUESTION);

    // Act
    List<ChatMessage> messages = builder(8000).requestMessages(context(PromptMode.CHAT), history);

    // Assert
    assertThat(messages).containsExactly(SUMMARY, QUESTION);
  }

  @Test
  void requestMessages_ChatWithRules_PutsRulesBeforeHistory() {
    // Arrange
    instructions.withGlobal("Отвечай кратко.");

    // Act
    List<ChatMessage> messages =
        builder(8000).requestMessages(context(PromptMode.CHAT), List.of(QUESTION));

    // Assert
    assertThat(messages).hasSize(2);
    assertThat(messages.getFirst().role()).isEqualTo(Role.SYSTEM);
    assertThat(messages.getFirst().content()).startsWith("# Rules from INIT.md")
        .endsWith("Отвечай кратко.");
    assertThat(messages.get(1)).isEqualTo(QUESTION);
  }

  @Test
  void requestMessages_WithCompactionSummary_MergesItAfterThePrompt() {
    // Arrange
    instructions.withGlobal("Отвечай кратко.");

    // Act
    List<ChatMessage> messages =
        builder(8000).requestMessages(context(PromptMode.CHAT), List.of(SUMMARY, QUESTION));

    // Assert
    assertThat(messages).hasSize(2);
    assertThat(messages.getFirst().content())
        .endsWith("Отвечай кратко.\n\nSummary of the earlier conversation:\nСводка");
  }

  @Test
  void requestMessages_EveryCall_ReadsRulesAgain() {
    // Arrange
    SystemPromptBuilder builder = builder(8000);
    builder.requestMessages(context(PromptMode.CHAT), List.of(QUESTION));

    // Act
    builder.requestMessages(context(PromptMode.CHAT), List.of(QUESTION));

    // Assert
    assertThat(instructions.requested()).containsExactly(CWD, CWD);
  }

  @Test
  void build_GlobalAndProjectMemory_PutsMemoryAfterRulesWithIdsAndScopes() {
    // Arrange
    instructions.withGlobal("Отвечай кратко.");
    MemoryEntry global = remember(MemoryScope.GLOBAL, "Пользователя зовут Эльдар", 1);
    MemoryEntry project = remember(MemoryScope.PROJECT, "Сборка: ./gradlew build", 2);
    remember(MemoryScope.PROJECT, OTHER, "Чужой проект", 3);

    // Act
    SystemPrompt prompt = builder(8000).build(context(PromptMode.AGENT));

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind).containsExactly(
        PromptSectionKind.BASE, PromptSectionKind.INSTRUCTIONS, PromptSectionKind.MEMORY);
    assertThat(prompt.sections().get(2).text()).isEqualTo("""
        # Memory
        Facts saved in earlier conversations with this user. Use them when they are relevant. \
        The rules from INIT.md take precedence over memory.

        - [%s] (global) Пользователя зовут Эльдар
        - [%s] (project) Сборка: ./gradlew build""".formatted(
            global.id().shortId(), project.id().shortId()));
  }

  @Test
  void build_MemoryDisabled_LeavesMemoryOut() {
    // Arrange
    remember(MemoryScope.GLOBAL, "Пользователя зовут Эльдар", 1);

    // Act
    SystemPrompt prompt =
        builder(8000).build(new PromptContext(PromptMode.CHAT, CWD, false));

    // Assert
    assertThat(prompt.sections()).isEmpty();
    assertThat(prompt.text()).isEmpty();
  }

  @Test
  void build_ChatFolder_SeesOnlyGlobalMemory() {
    // Arrange
    remember(MemoryScope.GLOBAL, "Общий факт", 1);
    remember(MemoryScope.PROJECT, "Факт проекта", 2);

    // Act
    SystemPrompt prompt = builder(8000)
        .build(new PromptContext(PromptMode.CHAT, FakeInstructionsPort.CHATS, true));

    // Assert
    assertThat(prompt.text()).contains("Общий факт").doesNotContain("Факт проекта");
  }

  @Test
  void build_MemoryOverLimit_KeepsNewestEntriesInListOrder() {
    // Arrange
    MemoryEntry oldest = remember(MemoryScope.GLOBAL, "a".repeat(10), 1);
    MemoryEntry newest = remember(MemoryScope.GLOBAL, "b".repeat(10), 3);
    MemoryEntry middle = remember(MemoryScope.GLOBAL, "c".repeat(10), 2);

    // Act
    SystemPrompt prompt = new SystemPromptBuilder(instructions, memoryCatalog, skills.catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(),
        criteria -> List.of(), new PromptPolicy(8000, 70, 4000, 4000))
        .build(context(PromptMode.CHAT));

    // Assert
    assertThat(prompt.text())
        .doesNotContain(oldest.text())
        .contains(newest.id().shortId() + "] (global) " + newest.text() + "\n- ["
            + middle.id().shortId())
        .endsWith("\n[1 more entries did not fit the limit of the memory.]");
  }

  @Test
  void build_MemoryOverLimitWithQuestion_KeepsTheClosestEntryThenTheNewest() {
    // Arrange: 34 characters per line, half of the limit holds one entry
    MemoryEntry close = remember(MemoryScope.GLOBAL, "a".repeat(10), 1);
    MemoryEntry middle = remember(MemoryScope.GLOBAL, "b".repeat(10), 2);
    MemoryEntry newest = remember(MemoryScope.GLOBAL, "c".repeat(10), 3);
    embeddings.place(close.text(), 0, 1, 0, 0);
    embeddings.place("question", 0, 1, 0, 0);

    // Act
    SystemPrompt prompt = new SystemPromptBuilder(instructions, memoryCatalog, skills.catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(),
        criteria -> List.of(), new PromptPolicy(8000, 70, 4000, 4000))
        .build(new PromptContext(
            PromptMode.CHAT, CWD, true, false, false, false, false, null, "question"));

    // Assert
    assertThat(prompt.text()).contains(close.text(), newest.text())
        .doesNotContain(middle.text());
  }

  @Test
  void build_MemoryWithinLimit_DoesNotEmbedTheQuestion() {
    // Arrange
    remember(MemoryScope.GLOBAL, "Факт", 1);

    // Act
    SystemPrompt prompt = builder(8000).build(new PromptContext(
        PromptMode.CHAT, CWD, true, false, false, false, false, null, "question"));

    // Assert
    assertThat(prompt.text()).endsWith("Факт");
    assertThat(embeddings.embedded()).isEmpty();
  }

  @Test
  void requestMessages_EveryCall_ReadsMemoryAgain() {
    // Arrange
    SystemPromptBuilder builder = builder(8000);
    builder.requestMessages(context(PromptMode.CHAT), List.of(QUESTION));
    remember(MemoryScope.GLOBAL, "Новый факт", 1);

    // Act
    List<ChatMessage> messages =
        builder.requestMessages(context(PromptMode.CHAT), List.of(QUESTION));

    // Assert
    assertThat(messages.getFirst().content()).startsWith("# Memory").endsWith("Новый факт");
  }

  @Test
  void build_SkillToolOffered_ListsSkillsAfterRulesAndBeforeMemory() {
    // Arrange
    instructions.withProject(CWD, "Правило");
    skills.global("review", "Review a change", "Шаги ревью")
        .project(CWD, "commit-message", "Write a commit message", "Шаги коммита");
    remember(MemoryScope.GLOBAL, "Факт", 1);

    // Act
    SystemPrompt prompt = builder(8000)
        .build(new PromptContext(PromptMode.CHAT, CWD, true, false, true));

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind).containsExactly(
        PromptSectionKind.INSTRUCTIONS, PromptSectionKind.SKILLS, PromptSectionKind.MEMORY);
    assertThat(prompt.sections().get(1).text())
        .startsWith("# Skills\n")
        .contains("call skill with its name")
        .endsWith("\n- commit-message: Write a commit message\n- review: Review a change")
        .doesNotContain("Шаги");
  }

  @Test
  void build_WithoutSkillTool_LeavesSkillsOut() {
    // Arrange
    skills.global("review", "Review a change", "Шаги ревью");

    // Act
    SystemPrompt prompt = builder(8000).build(new PromptContext(PromptMode.CHAT, CWD, false));

    // Assert
    assertThat(prompt.sections()).isEmpty();
  }

  @Test
  void build_ChatWithProjectSkills_ListsOnlyGlobalOnes() {
    // Arrange
    skills.global("review", "Review a change", "Шаги")
        .project(FakeInstructionsPort.CHATS, "local", "Project only", "Шаги");

    // Act
    SystemPrompt prompt = builder(8000).build(
        new PromptContext(PromptMode.CHAT, FakeInstructionsPort.CHATS, false, false, true));

    // Assert
    assertThat(prompt.text()).contains("- review: Review a change").doesNotContain("local");
  }

  @Test
  void build_SkillsOverLimit_ListsThoseThatFitAndCountsTheRest() {
    // Arrange
    skills.global("alpha", "a".repeat(20), "Шаги").global("beta", "b".repeat(20), "Шаги");

    // Act
    SystemPrompt prompt = new SystemPromptBuilder(instructions, memoryCatalog, skills.catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(),
        criteria -> List.of(), new PromptPolicy(8000, 4000, 40, 4000)).build(
            new PromptContext(PromptMode.CHAT, CWD, false, false, true));

    // Assert
    assertThat(prompt.text())
        .contains("- alpha: " + "a".repeat(20))
        .doesNotContain("beta")
        .endsWith("\n[1 more skills did not fit the limit of the list.]");
  }

  @Test
  void build_FragmentsOverTheLimit_KeepsTheClosest() {
    // Arrange
    SearchKnowledgeQuery search = criteria -> List.of(hit("near"), hit("far"));

    // Act
    SystemPrompt prompt = knowledgePrompt(search, 50);

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind)
        .containsExactly(PromptSectionKind.KNOWLEDGE);
    assertThat(prompt.text()).endsWith("## docs: /docs/a.md, lines 1-3\nnear");
  }

  @Test
  void build_SearchFails_SaysWhyInsteadOfFailingTheTurn() {
    // Arrange
    SearchKnowledgeQuery search = criteria -> {
      throw new EmbeddingModelMismatchException("docs", "old", "new");
    };

    // Act
    SystemPrompt prompt = knowledgePrompt(search, 4000);

    // Assert
    assertThat(prompt.text()).contains("could not be searched", "reindex the collection");
  }

  @Test
  void build_Agent_PutsTheRoleAndItsSkillsAfterTheBase() {
    // Arrange
    instructions.withProject(CWD, "Rule");
    remember(MemoryScope.GLOBAL, "Shared fact", 1);
    skills.global("review", "How to review", "Read the diff.\n").global("other", "Other", "Body");
    InMemoryKnowledgeCatalogPort knowledge = new InMemoryKnowledgeCatalogPort();
    knowledge.global("docs", true);
    SystemPromptBuilder builder = new SystemPromptBuilder(instructions, memoryCatalog,
        skills.catalog(), knowledge.catalog(), criteria -> List.of(),
        new PromptPolicy(8000, 4000, 4000, 4000));

    // Act
    SystemPrompt prompt = builder.build(agentContext(
        PermissionMode.AUTO, "You review Java.\n", "gone", "review"));

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind).containsExactly(
        PromptSectionKind.BASE, PromptSectionKind.AGENT, PromptSectionKind.AGENT_SKILLS,
        PromptSectionKind.INSTRUCTIONS, PromptSectionKind.SKILLS, PromptSectionKind.KNOWLEDGE);
    assertThat(prompt.sections().get(1).text()).endsWith("\n\nYou review Java.");
    assertThat(prompt.sections().get(2).text()).endsWith("\n\n## review, folder "
        + InMemorySkillCatalogPort.GLOBAL.resolve("review")
        + "\nRead the diff.\n\nOther files of the skill folder:\n- template.md");
    assertThat(prompt.sections().get(4).text()).contains("- other: Other", "- review: How to");
  }

  @Test
  void build_AgentWithOnlyRemovedSkillsAndNoRole_HasNoSectionsOfItsOwn() {
    // Act
    SystemPrompt prompt = builder(8000).build(agentContext(PermissionMode.AUTO, " ", "gone"));

    // Assert
    assertThat(prompt.sections()).extracting(PromptSection::kind)
        .containsExactly(PromptSectionKind.BASE);
  }

  @Test
  void build_AgentInPlanMode_IsNotSentToPresentPlan() {
    // Act
    SystemPrompt prompt = builder(8000).build(agentContext(PermissionMode.PLAN, "Role"));

    // Assert
    assertThat(prompt.text()).contains("# Plan mode").doesNotContain("present_plan");
  }

  @Test
  void build_NodeWithoutAgent_HasThePromptOfATurnWithoutAProfile() {
    // Arrange
    AgentProfile node = new AgentProfile("ollama", "m", false, List.of("read_file"), List.of(),
        null, null, null, null);

    // Act
    String withProfile = builder(8000).build(new PromptContext(PromptMode.AGENT, CWD, false,
        false, false, false, false, false, null, null, node, false)).text();
    String without = builder(8000).build(new PromptContext(PromptMode.AGENT, CWD, false,
        false, false, false, false, false, null, null, null, false)).text();

    // Assert
    assertThat(withProfile).isEqualTo(without);
  }

  /** The context of an agent that may call {@code skill} and {@code knowledge_search}. */
  private static PromptContext agentContext(PermissionMode mode, String role,
      String... skillNames) {
    AgentProfile profile = new AgentProfile("ollama", "m", false, null, List.of(skillNames),
        role, new AgentName("reviewer"), null, null);
    ToolTurn turn = new ToolTurn(SessionId.newId(), CWD, ProviderId.OLLAMA, "m", "Task", false,
        false, false, "", false, PromptMode.AGENT, mode, profile);
    return TurnTools.promptContext(turn, List.of(
        new ToolSpec("skill", "", "{}", ToolSource.BUILTIN, null),
        new ToolSpec("knowledge_search", "", "{}", ToolSource.BUILTIN, null)), null);
  }

  private SystemPrompt knowledgePrompt(SearchKnowledgeQuery search, int maxChars) {
    return new SystemPromptBuilder(instructions, memoryCatalog, skills.catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(), search,
        new PromptPolicy(8000, 4000, 4000, maxChars)).build(new PromptContext(
            PromptMode.CHAT, CWD, false, false, false, false, false, "question", null));
  }

  private static KnowledgeHitResult hit(String text) {
    return new KnowledgeHitResult("docs", "/docs/a.md", 1, 3, null, 0.5, text);
  }

  private MemoryEntry remember(MemoryScope scope, String text, int minute) {
    return remember(scope, CWD, text, minute);
  }

  private MemoryEntry remember(MemoryScope scope, Path project, String text, int minute) {
    Instant at = NOW.plusSeconds(60L * minute);
    MemoryEntry entry = new MemoryEntry(MemoryId.newId(), scope,
        scope == MemoryScope.GLOBAL ? null : project, text, at, at, null);
    memory.save(entry);
    return entry;
  }

  private static PromptContext context(PromptMode mode) {
    return new PromptContext(mode, CWD, true);
  }

  private SystemPromptBuilder builder(int maxChars) {
    return new SystemPromptBuilder(instructions, memoryCatalog, skills.catalog(),
        new InMemoryKnowledgeCatalogPort().catalog(),
        criteria -> List.of(), new PromptPolicy(maxChars, 4000, 4000, 4000));
  }
}
