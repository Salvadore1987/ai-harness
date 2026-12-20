package dev.localllm.harness.infrastructure.in.shared;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * How user messages are handled: a plain chat, or an agent with one of the permission modes
 * (ADR-015).
 */
public enum SessionMode {
  /** Plain chat: the model answers without the tools of the agent. */
  CHAT,
  /** Agent that only reads the project. */
  PLAN,
  /** Agent that asks before every change, command and request to the network. */
  MANUAL,
  /** Agent that changes files of the project without a question. */
  ACCEPT_EDITS,
  /** Agent that asks only before dangerous commands and changes outside the project. */
  AUTO;

  /** The modes of an agent as the user types them. */
  public static final String AGENT_MODES = "plan|manual|accept-edits|auto";

  /** Why a project does not take {@link #CHAT} with a model that can call tools. */
  public static final String CHAT_REFUSED = "В проекте режим chat — только для моделей без "
      + "инструментов. "
      + "Чтобы модель ничего не меняла, выберите режим plan; manual спрашивает перед каждым "
      + "изменением";

  private static final String AUTO_SYNONYM = "agent";

  /**
   * Finds a mode by the name the user types, case ignored.
   *
   * @param name label of a mode, or {@code agent} for {@link #AUTO}
   * @return the mode; empty for another name
   */
  public static Optional<SessionMode> find(String name) {
    if (AUTO_SYNONYM.equalsIgnoreCase(name)) {
      return Optional.of(AUTO);
    }
    return Arrays.stream(values()).filter(mode -> mode.label().equalsIgnoreCase(name)).findFirst();
  }

  /**
   * Name of the mode for the user.
   *
   * @return for example {@code accept-edits}
   */
  public String label() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }
}
