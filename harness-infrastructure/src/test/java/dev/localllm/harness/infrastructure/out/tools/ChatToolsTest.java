package dev.localllm.harness.infrastructure.out.tools;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

class ChatToolsTest {

  private final ChatTools tools = new ChatTools();

  @Test
  void createChat_WithMessage_TellsWhenTheChatOpens() {
    // Act
    String result = tools.createChat("Расскажи про GraalVM");

    // Assert
    assertThat(result).startsWith("The new chat opens when this answer ends.");
  }

  @Test
  void createChat_BlankMessage_IsRefused() {
    // Act & Assert
    assertThatIllegalArgumentException().isThrownBy(() -> tools.createChat("  "));
  }
}
