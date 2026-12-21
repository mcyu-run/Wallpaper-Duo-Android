package dev.thor.duo;

import java.io.*;
import java.security.*;
import java.util.*;

/** Identity of the imported source, independent of its display name and playback variants. */
final class ImportIdentity {
  private static final List<String> PACKAGES = Arrays.asList("input.zip", "mobile.mpkg");
  private static final List<String> FILES = Arrays.asList("scene.pkg", "movie.mp4", "image.png");
  final File root;
  final List<String> paths = new ArrayList<>();
  long bytes;

  ImportIdentity(File root, boolean folder) throws IOException {
    this.root = root;
    if (!folder) {
      for (String path : PACKAGES)
        if (new File(root, path).isFile()) {
          add(path);
          return;
        }
      for (String path : FILES)
        if (new File(root, path).isFile()) {
          add(path);
          return;
        }
      throw new FileNotFoundException(root.getName());
    }
    collect(root, "");
    Collections.sort(paths);
  }

  ImportIdentity(String path, long size) {
    root = null;
    paths.add(path);
    bytes = size;
  }

  static boolean wasFolder(File dir, String origin) {
    if (!origin.isEmpty()) return origin.equals("folder");
    for (String path : PACKAGES) if (new File(dir, path).isFile()) return false;
    // Older imports have no channel metadata. An unpacked project can have
    // extra resources beside scene.pkg, unlike a standalone package import.
    return new File(dir, "scene.json").exists()
        || new File(dir, "project.json").exists()
        || new File(dir, "materials").isDirectory()
        || new File(dir, "models").isDirectory()
        || (new File(dir, "scene.pkg").isFile() && hasExtraResources(dir));
  }

  private static boolean hasExtraResources(File dir) {
    File[] files = dir.listFiles();
    if (files != null)
      for (File f : files)
        if (!f.getName().equals("scene.pkg") && !variant(f.getName())) return true;
    return false;
  }

  private static boolean variant(String name) {
    return name.equals("small.mp4") || name.equals("video.partial");
  }

  private void add(String path) {
    paths.add(path);
    bytes += new File(root, path).length();
  }

  private void collect(File dir, String prefix) throws IOException {
    File[] files = dir.listFiles();
    if (files == null) throw new IOException("Unreadable directory");
    for (File file : files) {
      String path = prefix + file.getName();
      if (variant(path)) continue;
      if (file.isDirectory()) collect(file, path + "/");
      else add(path);
    }
  }

  String key() throws IOException {
    return key(null);
  }

  // A known-size document can be compared before allocating any storage.
  String key(InputStream document) throws IOException {
    MessageDigest digest;
    try {
      digest = MessageDigest.getInstance("SHA-256");
    } catch (NoSuchAlgorithmException e) {
      throw new AssertionError(e);
    }
    byte[] buffer = new byte[128 * 1024];
    try (DataOutputStream out =
        new DataOutputStream(
            new DigestOutputStream(
                new OutputStream() {
                  @Override
                  public void write(int value) {}

                  @Override
                  public void write(byte[] b, int offset, int length) {}
                },
                digest))) {
      for (String path : paths) {
        File f = document == null ? new File(root, path) : null;
        out.writeUTF(path);
        out.writeLong(document == null ? f.length() : bytes);
        try (InputStream in = document == null ? new FileInputStream(f) : document) {
          int count;
          while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
        }
      }
    }
    StringBuilder hex = new StringBuilder(64);
    for (byte b : digest.digest())
      hex.append(Character.forDigit((b >>> 4) & 15, 16)).append(Character.forDigit(b & 15, 16));
    return hex.toString();
  }
}
