package dev.localllm.harness.application.service;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;

import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;
import dev.localllm.harness.application.model.SessionInfo;
import dev.localllm.harness.application.port.out.KnowledgeSettingsPort;
import dev.localllm.harness.application.port.out.SessionCatalogPort;
import dev.localllm.harness.application.port.out.SessionSettingsPort;

/**
 * Stores the metadata of a session on its first answered turn, with its switches, so that
 * a resumed session keeps them.
 */
public class SessionRegistrar {

  private static final int TITLE_LENGTH = 60;

  private final SessionCatalogPort sessionCatalogPort;
  private final SessionSettingsPort sessionSettingsPort;
  private final KnowledgeSettingsPort knowledgeSettingsPort;
  private final Clock clock;

  /**
   * Creates the registrar.
   *
   * @param sessionCatalogPort session metadata storage
   * @param sessionSettingsPort storage of the memory and the autostart switch
   * @param knowledgeSettingsPort storage of the knowledge base switch
   * @param clock source of the session creation time
   */
  public SessionRegistrar(SessionCatalogPort sessionCatalogPort,
      SessionSettingsPort sessionSettingsPort, KnowledgeSettingsPort knowledgeSettingsPort,
      Clock clock) {
    this.sessionCatalogPort = sessionCatalogPort;
    this.sessionSettingsPort = sessionSettingsPort;
    this.knowledgeSettingsPort = knowledgeSettingsPort;
    this.clock = clock;
  }

  /**
   * Registers the session unless it is already known; the title is the beginning of the first
   * user message on a single line.
   *
   * @param sessionId session identifier
   * @param workingDirectory directory the session works in
   * @param provider provider of the session
   * @param model model of the first turn
   * @param firstMessage text of the first user message
   * @param memoryEnabled memory switch of the session
   * @param knowledgeEnabled knowledge base switch of the session
   * @param agentAutostart autostart switch of the agents of the session
   */
  public void registerIfNew(SessionId sessionId, Path workingDirectory, ProviderId provider,
      String model, String firstMessage, boolean memoryEnabled, boolean knowledgeEnabled,
      boolean agentAutostart) {
    if (sessionCatalogPort.find(sessionId).isEmpty()) {
      sessionCatalogPort.register(new SessionInfo(sessionId, workingDirectory, provider, model,
          title(firstMessage), Instant.now(clock), 0));
      sessionSettingsPort.saveMemoryEnabled(sessionId, memoryEnabled);
      knowledgeSettingsPort.saveKnowledgeEnabled(sessionId, knowledgeEnabled);
      sessionSettingsPort.saveAgentAutostart(sessionId, agentAutostart);
    }
  }

  /** Attached files do not belong to the title. */
  private static String title(String text) {
    String singleLine = text.split("\n\n<file path=\"", 2)[0].strip().replaceAll("\\s+", " ");
    return singleLine.length() <= TITLE_LENGTH ? singleLine : singleLine.substring(0, TITLE_LENGTH);
  }
}
