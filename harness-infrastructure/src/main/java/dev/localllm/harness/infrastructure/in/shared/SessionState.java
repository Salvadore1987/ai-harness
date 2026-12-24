package dev.localllm.harness.infrastructure.in.shared;

import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

import dev.localllm.harness.application.dto.result.ModelSummaryResult;
import dev.localllm.harness.application.dto.result.ProviderResult;
import dev.localllm.harness.application.dto.result.SessionSummaryResult;
import dev.localllm.harness.application.model.ProviderId;
import dev.localllm.harness.application.model.SessionId;

/**
 * Mutable state of the conversation an input adapter drives: current session, provider, model,
 * mode and thinking.
 *
 * <p>Shared by the CLI and the desktop RPC adapter; display options stay with each adapter.
 */
public final class SessionState {

  private final Path workingDirectory;
  private @Nullable SessionId sessionId;
  private @Nullable String title;
  private ProviderId provider = ProviderId.OLLAMA;
  private String model;
  private boolean thinkingEnabled;
  private boolean thinkingSupported = true;
  private boolean toolsSupported = true;
  private SessionMode mode = SessionMode.CHAT;
  private boolean project = true;
  private boolean memoryDefault = true;
  private boolean memoryEnabled = true;
  private boolean knowledgeDefault = true;
  private boolean knowledgeEnabled = true;
  private boolean agentAutostartDefault;
  private boolean agentAutostart;

  /**
   * Creates the state before the first session is opened.
   *
   * @param model initial model tag
   * @param thinkingEnabled whether thinking is requested initially
   * @param workingDirectory directory the harness works in
   */
  public SessionState(String model, boolean thinkingEnabled, Path workingDirectory) {
    this.model = model;
    this.thinkingEnabled = thinkingEnabled;
    this.workingDirectory = workingDirectory.toAbsolutePath().normalize();
  }

  /**
   * A state in another directory with the same provider, model, mode, thinking and model
   * capabilities, and no session yet. Changes to the copy do not touch this state.
   *
   * @param directory directory the copy works in
   * @return the copy
   */
  public SessionState copyIn(Path directory) {
    SessionState copy = new SessionState(model, thinkingEnabled, directory);
    copy.provider = provider;
    copy.thinkingSupported = thinkingSupported;
    copy.toolsSupported = toolsSupported;
    copy.mode = mode;
    copy.memoryDefault = memoryDefault;
    copy.memoryEnabled = memoryEnabled;
    copy.knowledgeDefault = knowledgeDefault;
    copy.knowledgeEnabled = knowledgeEnabled;
    copy.agentAutostartDefault = agentAutostartDefault;
    copy.agentAutostart = agentAutostart;
    return copy;
  }

  /**
   * A copy of this state in the same directory, with the same session.
   *
   * @return the copy
   */
  public SessionState copy() {
    SessionState copy = copyIn(workingDirectory);
    copy.sessionId = sessionId;
    copy.title = title;
    copy.project = project;
    return copy;
  }

  /**
   * Current session, {@code null} until the first session is started.
   *
   * @return session identifier
   */
  public @Nullable SessionId getSessionId() {
    return sessionId;
  }

  /**
   * Title of a resumed session, {@code null} for a new one.
   *
   * @return session title
   */
  public @Nullable String getTitle() {
    return title;
  }

  /**
   * Switches to a stored session, its provider and its switches (the global values when they
   * were never stored); the model is applied by the caller.
   *
   * @param resumed the session to continue
   */
  public void resume(SessionSummaryResult resumed) {
    this.sessionId = resumed.sessionId();
    this.title = resumed.title();
    this.provider = resumed.provider();
    Boolean storedMemory = resumed.memoryEnabled();
    this.memoryEnabled = storedMemory == null ? memoryDefault : storedMemory;
    Boolean storedKnowledge = resumed.knowledgeEnabled();
    this.knowledgeEnabled = storedKnowledge == null ? knowledgeDefault : storedKnowledge;
    Boolean storedAutostart = resumed.agentAutostart();
    this.agentAutostart = storedAutostart == null ? agentAutostartDefault : storedAutostart;
  }

  /**
   * Switches to a new, empty session with the global switches.
   *
   * @param newSessionId identifier of the new session
   */
  public void startNew(SessionId newSessionId) {
    this.sessionId = newSessionId;
    this.title = null;
    this.memoryEnabled = memoryDefault;
    this.knowledgeEnabled = knowledgeDefault;
    this.agentAutostart = agentAutostartDefault;
  }

  /**
   * Switches to a validated provider and its default model; the model is validated by the
   * caller, the session is started by the caller.
   *
   * @param selected the provider and its default model
   */
  public void applyProvider(ProviderResult selected) {
    this.provider = selected.provider();
    this.model = selected.defaultModel();
  }

  /**
   * Provider of the current session.
   *
   * @return provider
   */
  public ProviderId getProvider() {
    return provider;
  }

  /**
   * Current model tag.
   *
   * @return model tag
   */
  public String getModel() {
    return model;
  }

  /**
   * Whether thinking is requested for the next turns.
   *
   * @return thinking flag
   */
  public boolean isThinkingEnabled() {
    return thinkingEnabled;
  }

  /**
   * Changes the thinking flag.
   *
   * @param thinkingEnabled new thinking flag
   */
  public void setThinkingEnabled(boolean thinkingEnabled) {
    this.thinkingEnabled = thinkingEnabled;
  }

  /**
   * Whether the current model supports thinking.
   *
   * @return capability flag
   */
  public boolean isThinkingSupported() {
    return thinkingSupported;
  }

  /**
   * Whether the current model can call tools.
   *
   * @return capability flag
   */
  public boolean isToolsSupported() {
    return toolsSupported;
  }

  /**
   * Sets whether new sessions use the long-term memory, and switches the current one.
   *
   * @param enabled global value: {@code harness.memory.enabled} without {@code --no-memory}
   */
  public void setMemoryDefault(boolean enabled) {
    this.memoryDefault = enabled;
    this.memoryEnabled = enabled;
  }

  /**
   * Tells whether this session uses the long-term memory.
   *
   * @return the switch of the session
   */
  public boolean isMemoryEnabled() {
    return memoryEnabled;
  }

  /**
   * Switches the long-term memory of this session.
   *
   * @param memoryEnabled whether the session uses it
   */
  public void setMemoryEnabled(boolean memoryEnabled) {
    this.memoryEnabled = memoryEnabled;
  }

  /**
   * Sets whether new sessions search the knowledge base, and switches the current one.
   *
   * @param enabled global value: {@code harness.knowledge.enabled} without
   *     {@code --no-knowledge}
   */
  public void setKnowledgeDefault(boolean enabled) {
    this.knowledgeDefault = enabled;
    this.knowledgeEnabled = enabled;
  }

  /**
   * Tells whether this session searches the knowledge base.
   *
   * @return the switch of the session
   */
  public boolean isKnowledgeEnabled() {
    return knowledgeEnabled;
  }

  /**
   * Switches the knowledge base of this session.
   *
   * @param knowledgeEnabled whether the session searches it
   */
  public void setKnowledgeEnabled(boolean knowledgeEnabled) {
    this.knowledgeEnabled = knowledgeEnabled;
  }

  /**
   * Sets whether agents the model chose start without a question in new sessions, and switches
   * the current one.
   *
   * @param enabled global value: {@code harness.agent.autostart}
   */
  public void setAgentAutostartDefault(boolean enabled) {
    this.agentAutostartDefault = enabled;
    this.agentAutostart = enabled;
  }

  /**
   * Tells whether agents the model chose start without a question in this session.
   *
   * @return the switch of the session
   */
  public boolean isAgentAutostart() {
    return agentAutostart;
  }

  /**
   * Switches the autostart of the agents of this session.
   *
   * @param agentAutostart whether they start without a question
   */
  public void setAgentAutostart(boolean agentAutostart) {
    this.agentAutostart = agentAutostart;
  }

  /**
   * How user messages are handled.
   *
   * @return current mode
   */
  public SessionMode getMode() {
    return mode;
  }

  /**
   * Changes how user messages are handled.
   *
   * @param mode new mode
   */
  public void setMode(SessionMode mode) {
    this.mode = mode;
  }

  /**
   * Tells whether the working directory is a project and not the folder of the chats.
   *
   * @param project whether the directory is a project
   */
  public void setProject(boolean project) {
    this.project = project;
  }

  /**
   * Mode of a session in which the user has not chosen one.
   *
   * @return {@code MANUAL}; {@code CHAT} outside a project and for a model without tools
   */
  public SessionMode defaultMode() {
    return project && toolsSupported ? SessionMode.MANUAL : SessionMode.CHAT;
  }

  /**
   * Directory the harness works in.
   *
   * @return working directory
   */
  public Path getWorkingDirectory() {
    return workingDirectory;
  }

  /**
   * Selects a model by name before it is validated, for example the model of a resumed session.
   *
   * @param modelName model tag
   */
  public void applyModelName(String modelName) {
    this.model = modelName;
  }

  /**
   * Switches to a validated model; thinking is turned off if the model cannot think.
   *
   * @param selected the validated model
   * @return {@code true} if thinking had to be turned off
   */
  public boolean applyModel(ModelSummaryResult selected) {
    this.model = selected.name();
    this.thinkingSupported = selected.thinkingSupported();
    this.toolsSupported = selected.toolsSupported();
    boolean disabled = thinkingEnabled && !thinkingSupported;
    if (disabled) {
      thinkingEnabled = false;
    }
    return disabled;
  }
}
