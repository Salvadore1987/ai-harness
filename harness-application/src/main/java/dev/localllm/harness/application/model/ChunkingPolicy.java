package dev.localllm.harness.application.model;

/**
 * How documents are cut into chunks.
 *
 * @param maxChars longest chunk, in characters
 * @param overlapChars text a line window repeats from the previous chunk, in characters
 */
public record ChunkingPolicy(int maxChars, int overlapChars) {

  /** Chunks of about 400 tokens with an overlap of about 50 (ADR-012, section 4). */
  public static final ChunkingPolicy DEFAULT = new ChunkingPolicy(1500, 200);

  /**
   * Validates the policy.
   *
   * @param maxChars longest chunk, positive
   * @param overlapChars overlap, from zero to below {@code maxChars}
   */
  public ChunkingPolicy {
    if (maxChars <= 0 || overlapChars < 0 || overlapChars >= maxChars) {
      throw new IllegalArgumentException(
          "invalid chunking: max " + maxChars + ", overlap " + overlapChars);
    }
  }
}
