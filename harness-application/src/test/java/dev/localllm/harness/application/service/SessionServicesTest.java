package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import dev.localllm.harness.application.dto.command.CancelTurnCommand;
import dev.localllm.harness.application.dto.command.DeleteSessionCommand;
import dev.localllm.harness.application.dto.command.PurgeSessionsCommand;
import dev.localllm.harness.application.dto.command.ResumeSessionCommand;
import dev.localllm.harness.application.dto.command.StartSessionCommand;
import dev.localllm.harness.application.dto.command.ToggleAgentAutostartCommand;
import dev.localllm.harness.application.dto.command.ToggleKnowledgeCommand;
import dev.localllm.harness.application.dto.command.ToggleMemoryCommand;
import dev.localllm.harness.application.dto.query.ListSessionsCriteria;
import dev.localllm.harness.application.dto.result.MemoryToggleResult;
import dev.localllm.harness.application.dto.result.PurgedSessionsResult;
import dev.localllm.harness.application.dto.result.SessionResult;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.exception.ActiveSessionDeletionException;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.application.fixture.FakeAgentEnginePort;
import dev.localllm.harness.application.fixture.FakeChatModelPort;
import dev.localllm.harness.application.fixture.FakeProviderCatalogPort;
import dev.localllm.harness.application.fixture.FakeSessionCatalogPort;
import dev.localllm.harness.application.fixture.InMemorySessionSettingsPort;
import dev.localllm.harness.application.mapper.AgentApplicationMapper;
import dev.localllm.harness.application.mapper.KnowledgeApplicationMapper;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SessionServicesTest {

  private static final Path CWD = Path.of("/work/project");
  private static final Path OTHER = Path.of("/work/other");

  private final TurnApplicationMapper mapper = Mappers.getMapper(TurnApplicationMapper.class);
  private final FakeSessionCatalogPort catalog = new FakeSessionCatalogPort();
  private final InMemorySessionSettingsPort settings = new InMemorySessionSettingsPort();
  private final ResumeSessionService resume = new ResumeSessionService(catalog,
      new FakeProviderCatalogPort(
          FakeProviderCatalogPort.OLLAMA, FakeProviderCatalogPort.ANTHROPIC_UNAVAILABLE),
      settings, settings, mapper);

  @Test
  void startSession_Always_ReturnsNewTimeOrderedId() {
    // Arrange
    StartSessionService service = new StartSessionService(mapper);

    // Act
    SessionResult first = service.execute(new StartSessionCommand());
    SessionResult second = service.execute(new StartSessionCommand());

    // Assert
    assertThat(first.sessionId().value().version()).isEqualTo(7);
    assertThat(second.sessionId()).isNotEqualTo(first.sessionId());
  }

  @Test
  void resume_WithoutReference_ReturnsLatestSessionOfDirectory() {
    // Arrange
    SessionInfo older = register(CWD, "older", "2026-10-28T10:00:00Z");
    SessionInfo newer = register(CWD, "newer", "2026-10-29T10:00:00Z");
    register(OTHER, "elsewhere", "2026-10-30T10:00:00Z");

    // Act
    SessionSummaryResult result = resume.execute(new ResumeSessionCommand(CWD, ""));

    // Assert
    assertThat(result.sessionId()).isEqualTo(newer.sessionId()).isNotEqualTo(older.sessionId());
  }

  @Test
  void resume_StoredMemorySwitch_ReturnsIt() {
    // Arrange
    SessionInfo stored = register(CWD, "no memory", "2026-10-29T10:00:00Z");
    settings.saveMemoryEnabled(stored.sessionId(), true);
    settings.saveMemoryEnabled(stored.sessionId(), false);

    // Act
    SessionSummaryResult result = resume.execute(new ResumeSessionCommand(CWD, ""));

    // Assert
    assertThat(result.memoryEnabled()).isFalse();
  }

  @Test
  void resume_SessionWithoutMemorySwitch_ReturnsNoValue() {
    // Arrange
    register(CWD, "older format", "2026-10-29T10:00:00Z");

    // Act
    SessionSummaryResult result = resume.execute(new ResumeSessionCommand(CWD, ""));

    // Assert
    assertThat(result.memoryEnabled()).isNull();
  }

  @Test
  void toggleAgentAutostart_StoredSession_IsReturnedOnResume() {
    // Arrange
    SessionInfo stored = register(CWD, "stored", "2026-10-29T10:00:00Z");
    ToggleAgentAutostartService toggle = new ToggleAgentAutostartService(
        catalog, settings, Mappers.getMapper(AgentApplicationMapper.class));
    SessionId unstored = SessionId.newId();

    // Act
    toggle.execute(new ToggleAgentAutostartCommand(stored.sessionId(), true));
    toggle.execute(new ToggleAgentAutostartCommand(unstored, true));

    // Assert
    SessionSummaryResult result = resume.execute(new ResumeSessionCommand(CWD, ""));
    assertThat(result.agentAutostart()).isTrue();
    assertThat(settings.agentAutostart(unstored)).isEmpty();
  }

  @Test
  void toggleKnowledge_StoredSession_IsReturnedOnResume() {
    // Arrange
    SessionInfo stored = register(CWD, "stored", "2026-10-29T10:00:00Z");
    ToggleKnowledgeService toggle = new ToggleKnowledgeService(
        catalog, settings, Mappers.getMapper(KnowledgeApplicationMapper.class));

    // Act
    toggle.execute(new ToggleKnowledgeCommand(stored.sessionId(), false));

    // Assert
    SessionSummaryResult result = resume.execute(new ResumeSessionCommand(CWD, ""));
    assertThat(result.knowledgeEnabled()).isFalse();
    assertThat(result.memoryEnabled()).isNull();
  }

  @Test
  void toggleMemory_StoredSession_StoresSwitch() {
    // Arrange
    SessionInfo stored = register(CWD, "stored", "2026-10-29T10:00:00Z");
    ToggleMemoryService toggle = new ToggleMemoryService(catalog, settings, mapper);

    // Act
    MemoryToggleResult result =
        toggle.execute(new ToggleMemoryCommand(stored.sessionId(), false));

    // Assert
    assertThat(result.enabled()).isFalse();
    assertThat(settings.memoryEnabled(stored.sessionId())).contains(false);
  }

  @Test
  void toggleMemory_SessionWithoutTurns_StoresNothing() {
    // Arrange
    ToggleMemoryService toggle = new ToggleMemoryService(catalog, settings, mapper);

    // Act
    MemoryToggleResult result = toggle.execute(new ToggleMemoryCommand(SessionId.newId(), true));

    // Assert
    assertThat(result.enabled()).isTrue();
    assertThat(settings.writes()).isZero();
  }

  @Test
  void resume_WithUniquePrefix_ReturnsMatchingSession() {
    // Arrange
    SessionInfo session = register(CWD, "one", "2026-10-29T10:00:00Z");
    String prefix = session.sessionId().toString().substring(0, 13);

    // Act
    SessionSummaryResult result = resume.execute(new ResumeSessionCommand(CWD, prefix));

    // Assert
    assertThat(result.title()).isEqualTo("one");
  }

  @Test
  void resume_WithFullIdFromOtherDirectory_ReturnsThatSession() {
    // Arrange
    SessionInfo session = register(OTHER, "foreign", "2026-10-29T10:00:00Z");

    // Act
    SessionSummaryResult result =
        resume.execute(new ResumeSessionCommand(CWD, session.sessionId().toString()));

    // Assert
    assertThat(result.title()).isEqualTo("foreign");
  }

  @Test
  void resume_WithoutStoredSessions_ThrowsSessionNotFound() {
    // Act & Assert
    assertThatThrownBy(() -> resume.execute(new ResumeSessionCommand(CWD, "")))
        .isInstanceOf(SessionNotFoundException.class);
  }

  @Test
  void resume_WithAmbiguousPrefix_ThrowsSessionNotFound() {
    // Arrange
    register(CWD, "a", "2026-10-29T10:00:00Z");
    register(CWD, "b", "2026-10-29T11:00:00Z");

    // Act & Assert
    assertThatThrownBy(() -> resume.execute(new ResumeSessionCommand(CWD, "0")))
        .isInstanceOf(SessionNotFoundException.class)
        .hasMessageContaining("0");
  }

  @Test
  void resume_AnthropicSessionWithAnthropicAvailable_ReturnsItsProviderAndModel() {
    // Arrange
    SessionInfo stored = new SessionInfo(SessionId.newId(), CWD, ProviderId.ANTHROPIC,
        "claude-opus-5-5", "claude work", Instant.parse("2026-10-29T10:00:00Z"), 4);
    catalog.register(stored);
    ResumeSessionService service = new ResumeSessionService(catalog,
        new FakeProviderCatalogPort(FakeProviderCatalogPort.OLLAMA,
            FakeProviderCatalogPort.ANTHROPIC),
        settings, settings, mapper);

    // Act
    SessionSummaryResult result = service.execute(new ResumeSessionCommand(CWD, ""));

    // Assert
    assertThat(result.provider()).isEqualTo(ProviderId.ANTHROPIC);
    assertThat(result.model()).isEqualTo("claude-opus-5-5");
  }

  @Test
  void resume_SessionOfUnavailableProvider_ThrowsProviderUnavailable() {
    // Arrange
    catalog.register(new SessionInfo(SessionId.newId(), CWD, ProviderId.ANTHROPIC,
        "claude-opus-5-5", "claude work", Instant.parse("2026-10-29T10:00:00Z"), 4));
    ResumeSessionCommand command = new ResumeSessionCommand(CWD, "");

    // Act & Assert
    assertThatThrownBy(() -> resume.execute(command))
        .isInstanceOf(ProviderUnavailableException.class)
        .hasMessageContaining("anthropic");
  }

  @Test
  void listSessions_ForDirectory_ReturnsItsSessionsNewestFirst() {
    // Arrange
    register(CWD, "older", "2026-10-28T10:00:00Z");
    register(CWD, "newer", "2026-10-29T10:00:00Z");
    register(OTHER, "elsewhere", "2026-10-30T10:00:00Z");
    ListSessionsQueryService service = new ListSessionsQueryService(catalog, mapper);

    // Act
    List<SessionSummaryResult> result = service.execute(new ListSessionsCriteria(CWD));

    // Assert
    assertThat(result).extracting(SessionSummaryResult::title).containsExactly("newer", "older");
  }

  @Test
  void purgeSessions_ForDirectory_DeletesItsSessionsExceptCurrent() {
    // Arrange
    SessionInfo current = register(CWD, "current", "2026-10-29T10:00:00Z");
    register(CWD, "older", "2026-10-28T10:00:00Z");
    register(CWD, "oldest", "2026-10-27T10:00:00Z");
    SessionInfo foreign = register(OTHER, "elsewhere", "2026-10-30T10:00:00Z");
    PurgeSessionsService service = new PurgeSessionsService(catalog, mapper);

    // Act
    PurgedSessionsResult result =
        service.execute(new PurgeSessionsCommand(CWD, current.sessionId()));

    // Assert
    assertThat(result.deletedCount()).isEqualTo(2);
    assertThat(catalog.list(CWD)).extracting(SessionInfo::title).containsExactly("current");
    assertThat(catalog.find(foreign.sessionId())).isPresent();
  }

  @Test
  void purgeSessions_WithoutCurrentSession_DeletesAllSessionsOfDirectory() {
    // Arrange
    register(CWD, "one", "2026-10-29T10:00:00Z");
    PurgeSessionsService service = new PurgeSessionsService(catalog, mapper);

    // Act
    PurgedSessionsResult result = service.execute(new PurgeSessionsCommand(CWD, null));

    // Assert
    assertThat(result.deletedCount()).isEqualTo(1);
    assertThat(catalog.list(CWD)).isEmpty();
  }

  @Test
  void deleteSession_StoredSession_DeletesOnlyThatSession() {
    // Arrange
    SessionInfo current = register(CWD, "current", "2026-10-29T10:00:00Z");
    SessionInfo doomed = register(CWD, "doomed", "2026-10-28T10:00:00Z");
    register(CWD, "kept", "2026-10-27T10:00:00Z");
    DeleteSessionService service = new DeleteSessionService(catalog);

    // Act
    service.execute(new DeleteSessionCommand(doomed.sessionId(), current.sessionId()));

    // Assert
    assertThat(catalog.list(CWD)).extracting(SessionInfo::title)
        .containsExactly("current", "kept");
  }

  @Test
  void deleteSession_CurrentSession_ThrowsAndKeepsIt() {
    // Arrange
    SessionInfo current = register(CWD, "current", "2026-10-29T10:00:00Z");
    DeleteSessionService service = new DeleteSessionService(catalog);

    // Act / Assert
    assertThatThrownBy(() -> service.execute(
        new DeleteSessionCommand(current.sessionId(), current.sessionId())))
        .isInstanceOf(ActiveSessionDeletionException.class);
    assertThat(catalog.find(current.sessionId())).isPresent();
  }

  @Test
  void deleteSession_UnknownSession_ThrowsSessionNotFound() {
    // Arrange
    DeleteSessionService service = new DeleteSessionService(catalog);
    SessionId unknown = SessionId.newId();

    // Act / Assert
    assertThatThrownBy(() -> service.execute(new DeleteSessionCommand(unknown, null)))
        .isInstanceOf(SessionNotFoundException.class);
  }

  @Test
  void cancelTurn_Always_CancelsActiveStreamEngineTurnAndRequestsLoopStop() {
    // Arrange
    FakeChatModelPort chatModel = new FakeChatModelPort();
    TurnCancellation cancellation = new TurnCancellation();
    FakeAgentEnginePort engine = new FakeAgentEnginePort();
    CancelTurnService service = new CancelTurnService(chatModel, cancellation, engine);
    SessionId session = SessionId.newId();

    // Act
    service.execute(new CancelTurnCommand(session));

    // Assert
    assertThat(chatModel.cancelCount()).isEqualTo(1);
    assertThat(cancellation.isRequested()).isTrue();
    assertThat(engine.cancelled()).containsExactly(session);
  }

  private SessionInfo register(Path cwd, String title, String createdAt) {
    SessionInfo info = new SessionInfo(SessionId.newId(), cwd, ProviderId.OLLAMA, "qwen3.5:27b",
        title, Instant.parse(createdAt), 2);
    catalog.register(info);
    return info;
  }
}
