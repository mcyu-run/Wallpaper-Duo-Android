package dev.thor.duo;

import java.io.*;
import java.util.Arrays;

// A TEXS sequence references rectangular or rotated regions of the first atlas.
// Keep timestamps separate from the 16-second procedural effects clock.
final class Sheet {
  final float[] ends;
  final float[][] uv;
  final int w, h;

  private Sheet(int count, int width, int height) {
    ends = new float[count];
    uv = new float[count][9];
    w = width;
    h = height;
  }

  static int le(DataInputStream in) throws IOException {
    return Integer.reverseBytes(in.readInt());
  }

  static float value(DataInputStream in) throws IOException {
    float f = Float.intBitsToFloat(le(in));
    if (!Float.isFinite(f) || Math.abs(f) > 262144)
      throw new IOException(AppLanguage.message(R.string.bad_frame));
    return f;
  }

  static void skip(DataInputStream in, int size) throws IOException {
    if (size < 0 || size > Pack.MAX)
      throw new IOException(AppLanguage.message(R.string.extra_texture));
    while (size > 0) {
      int n = in.skipBytes(size);
      if (n <= 0) throw new EOFException();
      size -= n;
    }
  }

  static Sheet read(
      DataInputStream in, int ver, int mips, int width, int height, int firstW, int firstH)
      throws IOException {
    if (mips < 1 || mips > 24 || width < 1 || height < 1)
      throw new IOException(AppLanguage.message(R.string.animation_size));
    for (int i = 1; i < mips; i++) {
      skip(in, ver >= 2 ? 16 : 8);
      skip(in, le(in));
    }
    byte[] tag = new byte[9];
    in.readFully(tag);
    if (!Arrays.equals(tag, new byte[] {'T', 'E', 'X', 'S', '0', '0', '0', '3', 0}))
      throw new IOException(AppLanguage.message(R.string.sequence_version));
    int n = le(in), fw = le(in), fh = le(in);
    if (n < 1 || n > 16384 || fw < 1 || fh < 1 || fw > 65536 || fh > 65536)
      throw new IOException(AppLanguage.message(R.string.invalid_sequence));
    Sheet s = new Sheet(n, fw, fh);
    float end = 0, maxX = 0, maxY = 0;
    for (int i = 0; i < n; i++) {
      int page = le(in);
      if (page != 0) throw new IOException(AppLanguage.message(R.string.multiple_pages));
      float dt = value(in),
          x = value(in),
          y = value(in),
          a = value(in),
          b = value(in),
          c = value(in),
          d = value(in);
      if (Math.abs(a * d - b * c) < .00001f)
        throw new IOException(AppLanguage.message(R.string.empty_frame));
      s.ends[i] = end += dt > 0 ? dt : 1 / 30f;
      float[] m = s.uv[i];
      m[0] = a;
      m[1] = b;
      m[3] = c;
      m[4] = d;
      m[6] = x;
      m[7] = y;
      m[8] = 1;
      maxX = Math.max(maxX, x + Math.max(0, a) + Math.max(0, c));
      maxY = Math.max(maxY, y + Math.max(0, b) + Math.max(0, d));
    }
    // Mobile packages can keep the desktop layout but embed a smaller mip.
    if (maxX <= firstW + 1 && maxY <= firstH + 1 && (maxX >= firstW - 1 || maxY >= firstH - 1)) {
      width = firstW;
      height = firstH;
    }
    for (float[] m : s.uv) {
      for (int k = 0; k < 9; k += 3) {
        m[k] /= width;
        m[k + 1] /= height;
      }
    }
    return s;
  }

  float[] frame(long ms) {
    double t = ms * .001 % ends[ends.length - 1];
    int lo = 0, hi = ends.length - 1;
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (t < ends[mid]) hi = mid;
      else lo = mid + 1;
    }
    return uv[lo];
  }
}
