package dev.localllm.harness.application.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import dev.localllm.harness.application.dto.command.ResumeSessionCommand;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.exception.ProviderUnavailableException;
import dev.localllm.harness.application.exception.SessionNotFoundException;
import dev.localllm.harness.application.mapper.TurnApplicationMapper;
import dev.localllm.harness.application.model.ProviderInfo;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.port.in.ResumeSessionUseCase;
import dev.localllm.harness.application.port.out.KnowledgeSettingsPort;
import dev.localllm.harness.application.port.out.ProviderCatalogPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.SessionSettingsPort;

/**
 * Finds the session to continue: the latest of the directory, a full identifier from any
 * directory, or a unique identifier prefix among the sessions of the directory. A session whose
 * provider cannot be used in this run is not continued.
 */
public class ResumeSessionService implements ResumeSessionUseCase {

  private final SessionCatalogPort sessionCatalogPort;
  private final ProviderCatalogPort providerCatalogPort;
  private final SessionSettingsPort sessionSettingsPort;
  private final KnowledgeSettingsPort knowledgeSettingsPort;
  private final TurnApplicationMapper mapper;

  /**
   * Creates the service.
   *
   * @param sessionCatalogPort stored session metadata
   * @param providerCatalogPort providers and their availability
   * @param sessionSettingsPort stored memory and autostart switches of the session
   * @param knowledgeSettingsPort stored knowledge base switch of the session
   * @param mapper converts metadata into the result
   */
  public ResumeSessionService(SessionCatalogPort sessionCatalogPort,
      ProviderCatalogPort providerCatalogPort, SessionSettingsPort sessionSettingsPort,
      KnowledgeSettingsPort knowledgeSettingsPort, TurnApplicationMapper mapper) {
    this.sessionCatalogPort = sessionCatalogPort;
    this.providerCatalogPort = providerCatalogPort;
    this.sessionSettingsPort = sessionSettingsPort;
    this.knowledgeSettingsPort = knowledgeSettingsPort;
    this.mapper = mapper;
  }

  @Override
  public SessionSummaryResult execute(ResumeSessionCommand command) {
    String reference = command.reference().strip();
    SessionInfo session = resolve(command, reference)
        .orElseThrow(() -> new SessionNotFoundException(reference));
    Optional<ProviderInfo> provider = providerCatalogPort.find(session.provider());
    if (provider.filter(ProviderInfo::available).isEmpty()) {
      throw new ProviderUnavailableException(
          session.provider(), provider.map(ProviderInfo::kind).orElse(null));
    }
    return mapper.toResumedSession(session,
        sessionSettingsPort.memoryEnabled(session.sessionId()).orElse(null),
        knowledgeSettingsPort.knowledgeEnabled(session.sessionId()).orElse(null),
        sessionSettingsPort.agentAutostart(session.sessionId()).orElse(null));
  }

  private Optional<SessionInfo> resolve(ResumeSessionCommand command, String reference) {
    List<SessionInfo> sessions = sessionCatalogPort.list(command.workingDirectory());
    if (reference.isEmpty()) {
      return sessions.stream().findFirst();
    }
    Optional<SessionId> exact = parse(reference);
    if (exact.isPresent()) {
      return sessionCatalogPort.find(exact.get());
    }
    List<SessionInfo> matches = sessions.stream()
        .filter(session -> session.sessionId().toString().startsWith(reference))
        .toList();
    return matches.size() == 1 ? Optional.of(matches.getFirst()) : Optional.empty();
  }

  private static Optional<SessionId> parse(String reference) {
    try {
      return Optional.of(new SessionId(UUID.fromString(reference)));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }
}
