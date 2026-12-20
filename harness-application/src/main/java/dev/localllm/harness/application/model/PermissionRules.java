package dev.localllm.harness.application.model;

import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

/**
 * Permission rules of a project.
 *
 * <p>The list of dangerous commands catches mistakes of a model; it is not a sandbox, a script
 * can do the same unnoticed (ADR-015).
 *
 * @param allow calls that run without a question
 * @param ask dangerous commands, in addition to the built-in ones
 */
public record PermissionRules(List<PermissionRule> allow, List<PermissionRule> ask) {

  /** Rules of a project without settings. */
  public static final PermissionRules NONE = new PermissionRules(List.of(), List.of());

  private static final List<PermissionRule> DANGEROUS = Stream.of(
      "rm -*", "rm * -*", "sudo *",
      "git push*", "git -* push*", "git reset --hard*", "git reset * --hard*",
      "git -* reset *--hard*", "git clean*", "git -* clean*",
      "dd *", "mkfs*", "diskutil *", "shutdown*", "reboot*")
      .map(pattern -> new PermissionRule(PermissionRule.COMMAND_TOOL, pattern))
      .toList();

  /** What joins or nests commands in zsh; "(" covers $(…), =(…) and glob qualifiers. */
  private static final Pattern SEPARATORS = Pattern.compile("[;&|<>()`\\r\\n]");

  /**
   * Copies the lists.
   *
   * @param allow calls that run without a question
   * @param ask dangerous commands of the project
   */
  public PermissionRules {
    allow = List.copyOf(allow);
    ask = List.copyOf(ask);
  }

  /**
   * Tells whether a call runs without a question. A command that joins several ones is never
   * covered: a rule for its beginning would let the rest through.
   *
   * @param toolName called tool
   * @param command the command; {@code null} for a tool without one
   * @return {@code true} if an {@code allow} rule covers the call
   */
  public boolean allows(String toolName, @Nullable String command) {
    return (command == null || isSingle(command))
        && allow.stream().anyMatch(rule -> rule.covers(toolName, command));
  }

  /**
   * Tells whether a command line contains a dangerous command.
   *
   * @param command the command line
   * @return {@code true} if a built-in or a project rule matches the line or a part of it
   */
  public boolean isDangerous(String command) {
    List<String> parts = Stream.concat(Stream.of(command), SEPARATORS.splitAsStream(command))
        .map(PermissionRules::plain)
        .toList();
    return Stream.concat(DANGEROUS.stream(), ask.stream())
        .anyMatch(rule -> parts.stream().anyMatch(rule::occursIn));
  }

  /**
   * The rule that stops the questions about exactly this call.
   *
   * @param toolName called tool
   * @param command the command; {@code null} for a tool without one
   * @return the rule; {@code null} if no rule can cover only this command
   */
  public static @Nullable PermissionRule exactRule(String toolName, @Nullable String command) {
    if (command == null) {
      return new PermissionRule(toolName, null);
    }
    boolean exact = !command.isBlank() && isSingle(command) && command.indexOf('*') < 0;
    return exact ? new PermissionRule(toolName, command.strip()) : null;
  }

  private static boolean isSingle(String command) {
    return !SEPARATORS.matcher(command.strip()).find();
  }

  private static String plain(String part) {
    return part.replaceAll("[\"'\\\\]", "").replaceAll("[\\s{}]+", " ").strip();
  }
}
