package dev.localllm.harness.infrastructure.config;

import java.io.IOException;
import java.io.UncheckedIOException;

import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.jline.utils.InfoCmp.Capability;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Shared terminal used by the REPL and by the turn presentation.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(HarnessProperties.class)
public class TerminalConfig {

  /**
   * Opens the system terminal, falling back to a dumb terminal when output is redirected.
   *
   * <p>The terminal is always opened through FFM. In the native image both the default provider
   * order and an explicit list end up at {@code exec}, which starts {@code stty} processes and
   * costs about 300 ms; only a single named provider avoids it.
   *
   * <p>The terminal is bound to stdout. By default JLine switches to stderr when only stdout is
   * redirected, so {@code harness -p ... > answer.md} would print the answer to the console and
   * leave the file empty.
   *
   * @return the terminal
   */
  @Bean(destroyMethod = "close")
  public Terminal terminal() {
    try {
      Terminal terminal = TerminalBuilder.builder()
          .name("harness")
          .system(true)
          .provider(TerminalBuilder.PROP_PROVIDER_FFM)
          .systemOutput(TerminalBuilder.SystemOutput.SysOut)
          .dumb(true)
          .build();
      // JLine draws lines such as ─ with the alternate charset but never enables it: tmux and
      // screen would show the letters q and x instead.
      terminal.puts(Capability.ena_acs);
      terminal.flush();
      return terminal;
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot open the terminal", e);
    }
  }
}
