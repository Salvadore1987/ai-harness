package dev.localllm.harness.infrastructure.out.knowledge;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.localllm.harness.application.exception.KnowledgeBundleFormatException;

/**
 * Matrix of little-endian float32 in the NumPy NPY 1.0 format.
 */
final class NpyMatrix {

  private static final byte[] MAGIC =
      {(byte) 0x93, 'N', 'U', 'M', 'P', 'Y', 1, 0};
  /** The data begins at a multiple of this, as NumPy writes it. */
  private static final int ALIGNMENT = 64;
  /** NumPy writes the keys in this order too. */
  private static final Pattern HEADER = Pattern.compile("\\{'descr': '<f4', "
      + "'fortran_order': False, 'shape': \\((\\d+), (\\d+)\\), }\\s*");

  private NpyMatrix() {
  }

  /**
   * Writes a matrix.
   *
   * @param out receives the file; left open
   * @param rows rows of equal length
   * @param columns length of a row
   * @throws IOException if writing fails
   */
  static void write(OutputStream out, List<float[]> rows, int columns) throws IOException {
    String header = "{'descr': '<f4', 'fortran_order': False, 'shape': (" + rows.size() + ", "
        + columns + "), }";
    int unpadded = MAGIC.length + Short.BYTES + header.length() + 1;
    header += " ".repeat(Math.floorMod(-unpadded, ALIGNMENT)) + "\n";
    out.write(MAGIC);
    out.write(header.length() & 0xFF);
    out.write(header.length() >> Byte.SIZE);
    out.write(header.getBytes(StandardCharsets.US_ASCII));
    ByteBuffer buffer = ByteBuffer.allocate(columns * Float.BYTES)
        .order(ByteOrder.LITTLE_ENDIAN);
    for (float[] row : rows) {
      buffer.asFloatBuffer().put(row);
      out.write(buffer.array());
    }
  }

  /**
   * Reads a matrix of a known shape.
   *
   * @param in the file; left open
   * @param rows expected rows
   * @param columns expected length of a row
   * @return the rows
   * @throws IOException if reading fails or the data ends early
   * @throws KnowledgeBundleFormatException for another format or shape
   */
  static List<float[]> read(InputStream in, int rows, int columns) throws IOException {
    DataInputStream data = new DataInputStream(in);
    checkHeader(data, rows, columns);
    ByteBuffer buffer = ByteBuffer.allocate(columns * Float.BYTES)
        .order(ByteOrder.LITTLE_ENDIAN);
    List<float[]> matrix = new ArrayList<>(rows);
    for (int i = 0; i < rows; i++) {
      data.readFully(buffer.array());
      float[] row = new float[columns];
      buffer.asFloatBuffer().get(row);
      matrix.add(row);
    }
    return matrix;
  }

  private static void checkHeader(DataInputStream data, int rows, int columns)
      throws IOException {
    if (!Arrays.equals(data.readNBytes(MAGIC.length), MAGIC)) {
      throw new KnowledgeBundleFormatException("vectors.npy is not an NPY 1.0 file");
    }
    int length = data.readUnsignedByte() | data.readUnsignedByte() << Byte.SIZE;
    String header = new String(data.readNBytes(length), StandardCharsets.US_ASCII);
    Matcher matcher = HEADER.matcher(header);
    if (!matcher.matches()) {
      throw new KnowledgeBundleFormatException("vectors.npy is not a float32 matrix by rows");
    }
    String shape = matcher.group(1) + " x " + matcher.group(2);
    String expected = rows + " x " + columns;
    if (!shape.equals(expected)) {
      throw new KnowledgeBundleFormatException(
          "vectors.npy is " + shape + ", the manifest says " + expected);
    }
  }
}
