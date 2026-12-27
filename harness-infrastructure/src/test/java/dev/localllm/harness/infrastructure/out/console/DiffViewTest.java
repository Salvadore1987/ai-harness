package dev.localllm.harness.infrastructure.out.console;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DiffViewTest {

  @Test
  void of_Hunk_NumbersLinesAsInTheOldAndTheNewFile() {
    // Act
    DiffView view = DiffView.of("""
        +++ /work/a.txt
        @@ -9,4 +9,5 @@
         a
        -old
        ---x
        +new
        +++y
        +
         b
        """);

    // Assert
    assertThat(view.added()).isEqualTo(3);
    assertThat(view.removed()).isEqualTo(2);
    assertThat(view.lines()).extracting(DiffView.Line::text).containsExactly(
        "   9   a", "  10 - old", "  11 - --x", "  10 + new", "  11 + ++y", "  12 + ", "  13   b");
  }

  @Test
  void of_NoChange_IsEmpty() {
    // Act & Assert
    assertThat(DiffView.of("").lines()).isEmpty();
  }
}
