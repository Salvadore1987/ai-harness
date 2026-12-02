package dev.localllm.harness.adapter.anthropic.thinking;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

import com.anthropic.models.messages.MessageParam;
import com.anthropic.models.messages.Tool;

/**
 * Running SHA-256 digest of what a request sends before a point: {@code system}, {@code tools}
 * and the messages appended so far.
 *
 * <p>A thinking block is valid only while everything before it is the same as when Claude
 * produced it (the prefix check of preserved thinking). The digest of that prefix is stored with
 * the block and compared with the digest of the next request at the same point. Parts are
 * written through the {@code toString()} of the SDK types, which lists every field; a change of
 * the SDK version may change the digests, which only drops stored thinking once.
 */
final class PrefixDigest {

  private static final String FORMAT = "anthropic-prefix-v1";

  private final MessageDigest digest;

  /**
   * Starts a digest with the parts that come before every message.
   *
   * @param system system prompt of the request
   * @param tools tool definitions of the request
   */
  PrefixDigest(String system, List<Tool> tools) {
    try {
      digest = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is not available", e);
    }
    update(FORMAT);
    update(system);
    update(String.valueOf(tools.size()));
    tools.forEach(tool -> update(tool.toString()));
  }

  /**
   * Adds a message to the prefix.
   *
   * @param message message as sent
   */
  void append(MessageParam message) {
    update(message.toString());
  }

  /**
   * Digest of the prefix so far; the digest can still be extended.
   *
   * @return hex digest
   */
  String value() {
    return HexFormat.of().formatHex(copy().digest());
  }

  /**
   * Digest of the prefix extended by one message, without extending this digest.
   *
   * @param message message that would come next
   * @return hex digest
   */
  String valueWith(MessageParam message) {
    MessageDigest extended = copy();
    write(extended, message.toString());
    return HexFormat.of().formatHex(extended.digest());
  }

  private void update(String part) {
    write(digest, part);
  }

  private MessageDigest copy() {
    try {
      return (MessageDigest) digest.clone();
    } catch (CloneNotSupportedException e) {
      throw new IllegalStateException("SHA-256 digest cannot be copied", e);
    }
  }

  private static void write(MessageDigest target, String part) {
    byte[] bytes = part.getBytes(StandardCharsets.UTF_8);
    target.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
    target.update(bytes);
  }
}
