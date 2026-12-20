package dev.localllm.harness.infrastructure.out.tools;

import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import dev.localllm.harness.application.port.out.TurnOutputPort;

/**
 * {@code chat_create}: the model asks the client for another chat. The harness has one open
 * session, so the client opens the chat itself when it sees the call in a completed turn; the
 * tool only checks the message.
 */
@Component
public class ChatTools {

  /**
   * Accepts a request for a new chat.
   *
   * @param message first message of the chat
   * @return what happens next, for the model
   */
  @Tool(name = TurnOutputPort.CREATE_CHAT_TOOL,
      resultConverter = PlainTextResultConverter.class,
      description = """
      Open a new chat in the app and send its first message. Call it only when the user asks \
      to create, open or start another chat, at most once per answer. The new chat sees \
      nothing of this conversation. It opens, and its message is answered there, right after \
      you finish this answer: do not answer the message here.""")
  public String createChat(
      @ToolParam(description = "First message of the new chat, written as the user would write "
          + "it: the topic or the request they gave, in their language") String message) {
    if (message.isBlank()) {
      throw new IllegalArgumentException("The message of the new chat is empty");
    }
    return "The new chat opens when this answer ends. Tell the user so in one short sentence.";
  }
}
