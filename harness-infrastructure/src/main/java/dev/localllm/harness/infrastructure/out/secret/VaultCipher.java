package dev.localllm.harness.infrastructure.out.secret;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * AES-256-GCM of the vault: a random nonce for every encryption and the provider id as
 * additional authenticated data, so that an entry moved to another provider does not decrypt.
 */
public final class VaultCipher {

  /** Length of the master key in bytes. */
  public static final int KEY_BYTES = 32;

  /** Length of a GCM nonce in bytes. */
  public static final int NONCE_BYTES = 12;

  private static final int TAG_BITS = 128;
  private static final String TRANSFORMATION = "AES/GCM/NoPadding";
  private static final String AAD_PREFIX = "harness-vault-v1:";

  private final SecureRandom random;

  /**
   * Creates the cipher.
   *
   * @param random source of keys and nonces
   */
  public VaultCipher(SecureRandom random) {
    this.random = random;
  }

  /**
   * Generates a master key.
   *
   * @return {@value #KEY_BYTES} random bytes
   */
  public byte[] newKey() {
    byte[] key = new byte[KEY_BYTES];
    random.nextBytes(key);
    return key;
  }

  /**
   * Encrypts a value.
   *
   * @param key master key
   * @param context provider id the value belongs to
   * @param plaintext the value
   * @return nonce and ciphertext with the tag
   */
  public Sealed seal(byte[] key, String context, String plaintext) {
    byte[] nonce = new byte[NONCE_BYTES];
    random.nextBytes(nonce);
    try {
      Cipher cipher = cipher(Cipher.ENCRYPT_MODE, key, nonce, context);
      return new Sealed(nonce, cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("AES-GCM is not available: " + e.getMessage(), e);
    }
  }

  /**
   * Decrypts a value.
   *
   * @param key master key
   * @param context provider id the value belongs to
   * @param sealed nonce and ciphertext with the tag
   * @return the value
   * @throws AEADBadTagException if the key, the context or the data differ from the encryption
   */
  public String open(byte[] key, String context, Sealed sealed) throws AEADBadTagException {
    try {
      Cipher cipher = cipher(Cipher.DECRYPT_MODE, key, sealed.nonce(), context);
      return new String(cipher.doFinal(sealed.ciphertext()), StandardCharsets.UTF_8);
    } catch (AEADBadTagException e) {
      throw e;
    } catch (GeneralSecurityException e) {
      throw new IllegalStateException("AES-GCM is not available: " + e.getMessage(), e);
    }
  }

  private static Cipher cipher(int mode, byte[] key, byte[] nonce, String context)
      throws GeneralSecurityException {
    Cipher cipher = Cipher.getInstance(TRANSFORMATION);
    cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(TAG_BITS, nonce));
    cipher.updateAAD((AAD_PREFIX + context).getBytes(StandardCharsets.UTF_8));
    return cipher;
  }

  /**
   * An encrypted value.
   *
   * @param nonce GCM nonce
   * @param ciphertext ciphertext followed by the tag
   */
  @SuppressWarnings("ArrayRecordComponent")
  public record Sealed(byte[] nonce, byte[] ciphertext) {
  }
}
