package dev.thor.duo;

import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.util.*;

final class Tex {
  static int le(byte[] a, int i) {
    return (a[i] & 255) | ((a[i + 1] & 255) << 8);
  }

  static byte[] unpack(byte[] data, int size) throws IOException {
    if (size <= 0 || size > Pack.MAX) throw new IOException(AppLanguage.message(R.string.lz4_size));
    byte[] out = new byte[size];
    int i = 0, j = 0;
    while (i < data.length) {
      int tok = data[i++] & 255, n = tok >> 4;
      if (n == 15) {
        int b;
        do {
          b = data[i++] & 255;
          n += b;
        } while (b == 255);
      }
      System.arraycopy(data, i, out, j, n);
      i += n;
      j += n;
      if (i == data.length) break;
      int offset = le(data, i);
      i += 2;
      if (offset == 0 || offset > j)
        throw new IOException(AppLanguage.message(R.string.lz4_offset));
      n = (tok & 15) + 4;
      if (n == 19) {
        int b;
        do {
          b = data[i++] & 255;
          n += b;
        } while (b == 255);
      }
      for (int k = 0; k < n; k++, j++) out[j] = out[j - offset];
    }
    if (j != size) throw new IOException(AppLanguage.message(R.string.lz4_length));
    return out;
  }

  static int rgb(int x) {
    return ((((x >> 11) & 31) * 255 / 31) << 16)
        | ((((x >> 5) & 63) * 255 / 63) << 8)
        | ((x & 31) * 255 / 31);
  }

  static int mix(int a, int b, int x, int y) {
    int c = 0;
    for (int s = 0; s < 24; s += 8)
      c |= ((((a >> s) & 255) * x + ((b >> s) & 255) * y) / (x + y)) << s;
    return c;
  }

  static void bc(byte[] data, int w, int h, int fmt, int[] dst, int stride, int height, int step) {
    int[] c = new int[4], a = new int[8];
    int pos = 0;
    for (int y = 0; y < h; y += 4)
      for (int x = 0; x < w; x += 4) {
        long bits = 0;
        if (fmt == 4 || fmt == 6) {
          for (int k = 7; k >= 0; k--) bits = (bits << 8) | (data[pos + k] & 255);
          if (fmt == 4) {
            a[0] = data[pos] & 255;
            a[1] = data[pos + 1] & 255;
            bits >>>= 16;
            int d = a[0] > a[1] ? 7 : 5;
            for (int k = 1; k < d; k++) a[k + 1] = ((d - k) * a[0] + k * a[1]) / d;
            if (d == 5) {
              a[6] = 0;
              a[7] = 255;
            }
          }
          pos += 8;
        }
        int v0 = le(data, pos), v1 = le(data, pos + 2);
        c[0] = rgb(v0);
        c[1] = rgb(v1);
        boolean trans = fmt == 7 && v0 <= v1;
        c[2] = mix(c[0], c[1], trans ? 1 : 2, 1);
        c[3] = trans ? 0 : mix(c[0], c[1], 1, 2);
        int indices = le(data, pos + 4) | (le(data, pos + 6) << 16);
        pos += 8;
        for (int k = 0; k < 16; k++) {
          int xx = x + (k % 4), yy = y + (k / 4);
          if (xx % step != 0 || yy % step != 0 || xx / step >= stride || yy / step >= height)
            continue;
          int index = indices >>> (2 * k) & 3,
              alpha =
                  fmt == 4
                      ? a[(int) (bits >>> (3 * k)) & 7]
                      : fmt == 6
                          ? ((int) (bits >>> (4 * k)) & 15) * 17
                          : trans && index == 3 ? 0 : 255;
          dst[(yy / step) * stride + xx / step] = c[index] | (alpha << 24);
        }
      }
  }

  static int step(int w, int h, int limit) throws IOException {
    if (w <= 0 || h <= 0 || w > 32768 || h > 32768)
      throw new IOException(AppLanguage.message(R.string.bitmap_size));
    int step = 1;
    while ((long) w * h / step / step > limit || Math.max(w, h) / step > 4096) step *= 2;
    return step;
  }

  int width, height;
  Bitmap bitmap;
  Sheet sheet;
  // Mobile TEX format 5 carries raw RGBA8 ETC2/EAC blocks, sometimes
  // LZ4-wrapped. The stored mip can be smaller than the scene's canvas.
  ByteBuffer etc2;
  int encodedW, encodedH;
  float uMax = 1, vMax = 1;

  void mobile(int canvasW, int canvasH, int w, int h, byte[] data) throws IOException {
    step(w, h, 6000000);
    long size = 16L * ((w + 3) / 4) * ((h + 3) / 4);
    if (size != data.length) throw new IOException(AppLanguage.message(R.string.etc_length));
    if (canvasW < 1 || canvasH < 1 || canvasW > 65536 || canvasH > 65536)
      throw new IOException(AppLanguage.message(R.string.canvas_size));
    if (width <= 0 || width > canvasW) width = canvasW;
    if (height <= 0 || height > canvasH) height = canvasH;
    encodedW = w;
    encodedH = h;
    uMax = (float) width / canvasW;
    vMax = (float) height / canvasH;
    etc2 = ByteBuffer.allocateDirect(data.length);
    etc2.put(data);
    etc2.flip();
  }

  Tex(Pack p, String name, int limit) throws IOException {
    try (InputStream raw = p.stream(name);
        DataInputStream in = new DataInputStream(new BufferedInputStream(raw))) {
      int fmt = -1, w = 0, h = 0;
      byte[] data = null;
      if (name.toLowerCase(Locale.ROOT).endsWith(".tex")) {
        byte[] meta = new byte[59];
        in.readFully(meta);
        ByteBuffer hd = ByteBuffer.wrap(meta).order(ByteOrder.LITTLE_ENDIAN);
        if (meta[0] != 'T' || meta[3] != 'V' || meta[49] != 'B')
          throw new IOException(AppLanguage.message(R.string.unknown_tex));
        fmt = hd.getInt(18);
        width = hd.getInt(34);
        height = hd.getInt(38);
        int ver = meta[53] - '0';
        if (ver > 4 || ver < 1) throw new IOException(AppLanguage.message(R.string.texb_version));
        if (ver >= 3) in.readInt();
        if (ver >= 4) in.readInt();
        int mips = Sheet.le(in);
        w = Sheet.le(in);
        h = Sheet.le(in);
        boolean zipped = ver >= 2 && in.readInt() != 0;
        int original = ver >= 2 ? Integer.reverseBytes(in.readInt()) : 0;
        int n = Integer.reverseBytes(in.readInt());
        if (n <= 0 || n > Pack.MAX)
          throw new IOException(AppLanguage.message(R.string.texture_size));
        data = new byte[n];
        in.readFully(data);
        if (zipped) data = unpack(data, original);
        if ((hd.getInt(22) & 4) != 0 && hd.getInt(55) == 1) {
          try {
            sheet = Sheet.read(in, ver, mips, hd.getInt(26), hd.getInt(30), w, h);
            android.util.Log.i(
                "Duo",
                "TEXS "
                    + sheet.ends.length
                    + " frames "
                    + sheet.w
                    + "x"
                    + sheet.h
                    + " duration "
                    + sheet.ends[sheet.ends.length - 1]);
          } catch (IOException ex) {
            android.util.Log.w("Duo", "Atlas metadata unavailable: " + ex);
          }
        }
        if (fmt == 5 && 16L * ((w + 3L) / 4) * ((h + 3L) / 4) == data.length) {
          mobile(hd.getInt(26), hd.getInt(30), w, h, data);
          return;
        }
      }
      BitmapFactory.Options opts = new BitmapFactory.Options();
      opts.inJustDecodeBounds = true;
      if (data != null) BitmapFactory.decodeByteArray(data, 0, data.length, opts);
      else BitmapFactory.decodeStream(in, null, opts);
      if (opts.outWidth > 0) {
        w = opts.outWidth;
        h = opts.outHeight;
        opts.inJustDecodeBounds = false;
        opts.inPremultiplied = false;
        opts.inSampleSize = step(w, h, limit);
        opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
        if (data != null) bitmap = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        else
          try (InputStream again = p.stream(name)) {
            bitmap = BitmapFactory.decodeStream(again, null, opts);
          }
        if (bitmap == null) throw new IOException(AppLanguage.message(R.string.decode_bitmap));
        if (width <= 0 || width > w) width = w;
        if (height <= 0 || height > h) height = h;
        if (width < w || height < h) {
          Bitmap b =
              Bitmap.createBitmap(
                  bitmap,
                  0,
                  0,
                  Math.max(1, bitmap.getWidth() * width / w),
                  Math.max(1, bitmap.getHeight() * height / h));
          if (b != bitmap) {
            bitmap.recycle();
            bitmap = b;
          }
        }
        return;
      }
      if (data == null) throw new IOException(AppLanguage.message(R.string.unknown_image));
      int k = step(w, h, limit);
      if (width <= 0 || width > w) width = w;
      if (height <= 0 || height > h) height = h;
      int dw = (width + k - 1) / k, dh = (height + k - 1) / k;
      int[] colors = new int[dw * dh];
      if (fmt == 4 || fmt == 6 || fmt == 7) bc(data, w, h, fmt, colors, dw, dh, k);
      else if (fmt == 0 || fmt == 8 || fmt == 9) {
        int bytes = fmt == 0 ? 4 : fmt == 8 ? 2 : 1;
        for (int y = 0; y < dh; y++)
          for (int x = 0; x < dw; x++) {
            int i = (y * w + x) * k * bytes,
                r = data[i] & 255,
                g = bytes == 1 ? r : data[i + 1] & 255,
                b = bytes == 4 ? data[i + 2] & 255 : r;
            colors[y * dw + x] =
                (bytes == 4 ? (data[i + 3] << 24) : 0xff000000) | (r << 16) | (g << 8) | b;
          }
      } else throw new IOException(AppLanguage.message(R.string.tex_format, fmt));
      bitmap = Bitmap.createBitmap(dw, dh, Bitmap.Config.ARGB_8888);
      bitmap.setPremultiplied(false);
      bitmap.setPixels(colors, 0, dw, 0, 0, dw, dh);
    }
  }
}
