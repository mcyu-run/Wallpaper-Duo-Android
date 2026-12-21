package dev.thor.duo;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

final class Pack implements Closeable {
  static final int MAX = 96 << 20;
  final Map<String, Object> files = new LinkedHashMap<>();
  RandomAccessFile pkg;
  ZipFile zip;
  String version = "";
  long base;

  static String key(String s) {
    s = s.replace('\\', '/').toLowerCase(Locale.ROOT);
    while (s.startsWith("./")) s = s.substring(2);
    return s;
  }

  static boolean safe(String name) {
    return name.length() <= 1024
        && !name.startsWith("/")
        && !name.contains(":")
        && !name.contains("\0")
        && !Arrays.asList(name.split("/")).contains("..");
  }

  static long num(RandomAccessFile f) throws IOException {
    return Integer.toUnsignedLong(Integer.reverseBytes(f.readInt()));
  }

  static String str(RandomAccessFile f) throws IOException {
    long length = num(f);
    if (length < 1 || length > 2048) throw new IOException(AppLanguage.message(R.string.pkg_name));
    byte[] b = new byte[(int) length];
    f.readFully(b);
    return new String(b, StandardCharsets.UTF_8).replace("\0", "");
  }

  void readPkg(File file) throws IOException {
    pkg = new RandomAccessFile(file, "r");
    version = str(pkg);
    if (!version.matches("PKG[VM][0-9]{4}"))
      throw new IOException(AppLanguage.message(R.string.pkg_version));
    long n = num(pkg);
    if (n < 1 || n > 30000) throw new IOException(AppLanguage.message(R.string.pkg_count));
    long end = 0;
    for (int i = 0; i < n; i++) {
      String name = key(str(pkg));
      long off = num(pkg), size = num(pkg);
      if (!safe(name)) throw new IOException(AppLanguage.message(R.string.unsafe_path));
      files.put(name, new long[] {off, size});
      end = Math.max(end, off + size);
    }
    base = pkg.getFilePointer();
    if (end > pkg.length() - base)
      throw new IOException(AppLanguage.message(R.string.pkg_truncated));
  }

  void addFolder(File dir, String rel) throws IOException {
    File[] list = dir.listFiles();
    if (list == null) return;
    for (File f : list) {
      String path = key(rel + f.getName());
      if (f.isDirectory()) addFolder(f, path + "/");
      else files.put(path, f);
    }
  }

  static Pack open(File dir) throws IOException {
    Pack p = new Pack();
    try {
      File archive = new File(dir, "input.zip");
      if (archive.isFile()) {
        p.zip = new ZipFile(archive);
        Enumeration<? extends ZipEntry> it = p.zip.entries();
        Map<String, ZipEntry> all = new LinkedHashMap<>();
        String root = null;
        int count = 0;
        while (it.hasMoreElements()) {
          ZipEntry e = it.nextElement();
          String s = key(e.getName());
          if (++count > 30000 || !safe(s))
            throw new IOException(AppLanguage.message(R.string.zip_index));
          if (e.isDirectory() || s.startsWith("__macosx/")) continue;
          all.put(s, e);
          String name = s.substring(s.lastIndexOf('/') + 1);
          if (name.matches("scene\\.pkg|scene\\.json|project\\.json")) {
            String path = s.substring(0, s.lastIndexOf('/') + 1);
            if (root == null || path.length() < root.length()) root = path;
          }
        }
        if (root == null) throw new IOException(AppLanguage.message(R.string.zip_empty));
        for (Map.Entry<String, ZipEntry> e : all.entrySet())
          if (e.getKey().startsWith(root))
            p.files.put(e.getKey().substring(root.length()), e.getValue());
        File dest = new File(dir, "scene.pkg");
        if (p.has("scene.pkg") && !dest.exists()) {
          File temp = new File(dir, "import.tmp");
          copy(p.stream("scene.pkg"), temp, 1536L << 20);
          if (!temp.renameTo(dest)) throw new IOException(AppLanguage.message(R.string.scene_save));
        }
      } else p.addFolder(dir, "");
      if (new File(dir, "scene.pkg").isFile()) p.readPkg(new File(dir, "scene.pkg"));
      else if (new File(dir, "mobile.mpkg").isFile()) p.readPkg(new File(dir, "mobile.mpkg"));
      return p;
    } catch (Throwable ex) {
      p.close();
      throw ex;
    }
  }

  static long copy(InputStream src, File dest, long limit) throws IOException {
    if (src == null) throw new IOException(AppLanguage.message(R.string.cannot_open));
    try (InputStream in = src;
        OutputStream out = new BufferedOutputStream(new FileOutputStream(dest))) {
      byte[] buf = new byte[65536];
      int n;
      long total = 0;
      while ((n = in.read(buf)) != -1) {
        total += n;
        if (total > limit) throw new IOException(AppLanguage.message(R.string.storage));
        out.write(buf, 0, n);
      }
      return total;
    }
  }

  boolean has(String path) {
    return files.containsKey(key(path));
  }

  InputStream stream(String path) throws IOException {
    Object ref = files.get(key(path));
    if (ref instanceof File) return new FileInputStream((File) ref);
    if (ref instanceof ZipEntry) return zip.getInputStream((ZipEntry) ref);
    if (ref instanceof long[]) {
      long[] pos = (long[]) ref;
      pkg.seek(base + pos[0]);
      return new InputStream() {
        long left = pos[1];

        public int read() throws IOException {
          return left-- <= 0 ? -1 : pkg.read();
        }

        public int read(byte[] b, int off, int len) throws IOException {
          if (left <= 0) return -1;
          int n = pkg.read(b, off, (int) Math.min(left, len));
          if (n > 0) left -= n;
          return n;
        }
      };
    }
    throw new FileNotFoundException(path);
  }

  byte[] read(String path, int cap) throws IOException {
    try (InputStream in = stream(path)) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] b = new byte[16384];
      int n;
      while ((n = in.read(b)) > 0) {
        if (out.size() + n > cap) throw new IOException(AppLanguage.message(R.string.asset_size));
        out.write(b, 0, n);
      }
      return out.toByteArray();
    }
  }

  public void close() throws IOException {
    if (pkg != null) pkg.close();
    if (zip != null) zip.close();
  }
}
