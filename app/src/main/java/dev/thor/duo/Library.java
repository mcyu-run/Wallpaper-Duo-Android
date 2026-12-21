package dev.thor.duo;

import android.content.*;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class Library {
  static Context app;
  static File root;
  static boolean hasMaster, hasDemo;

  static SharedPreferences prefs;
  private static final Object imports = new Object();

  static synchronized void init(Context c) {
    if (app != null) return;
    app = c.getApplicationContext();
    try {
      List<String> files = Arrays.asList(app.getAssets().list(""));
      hasMaster = files.contains("master.mp4");
      hasDemo = files.contains("scene.pkg");
    } catch (IOException ignored) {
    }
    root = new File(app.getFilesDir(), "scenes");
    root.mkdirs();
    prefs = app.getSharedPreferences("duo", 0);
    Screens.init(app);
  }

  static String title(String id) {
    if (id.equals("master")) return AppLanguage.message(R.string.movie_demo);
    if (id.equals("demo"))
      return hasDemo
          ? AppLanguage.message(R.string.scene_demo)
          : AppLanguage.message(R.string.gradient_demo);
    return prefs.getString("name." + id, id);
  }

  static List<String> list() {
    List<String> a = new ArrayList<>();
    if (hasMaster) a.add("master");
    a.add("demo");
    for (String k : prefs.getAll().keySet())
      if (k.startsWith("name.") && !k.equals("name.demo")) a.add(k.substring(5));
    return a;
  }

  static File dir(String id) {
    return new File(root, id);
  }

  static File source(String id) throws Exception {
    File f = dir(id);
    if (id.equals("demo") && hasDemo && !new File(f, "scene.pkg").exists()) {
      f.mkdirs();
      {
        File tmp = new File(f, "copy.tmp");
        Pack.copy(app.getAssets().open("scene.pkg"), tmp, 1536L << 20);
        try {
          Pack.copy(app.getAssets().open("project.json"), new File(f, "project.json"), 16 << 20);
        } catch (IOException ignored) {
        }
        if (!tmp.renameTo(new File(f, "scene.pkg")))
          throw new IOException(AppLanguage.message(R.string.copy_error));
      }
    }
    return f;
  }

  static JSONObject json(Pack p, String name) throws Exception {
    return new JSONObject(
        new String(p.read(name, 12 << 20), StandardCharsets.UTF_8).replaceFirst("^\uFEFF", ""));
  }

  static String sceneFile(Pack p) throws Exception {
    if (p.has("scene.json")) return "scene.json";
    if (p.has("project.json")) {
      String path = json(p, "project.json").optString("file", "");
      if (path.toLowerCase(Locale.ROOT).endsWith(".json") && p.has(path)) return path;
    }
    throw new IOException(AppLanguage.message(R.string.no_scene));
  }

  static void remove(File f) {
    File[] children = f.listFiles();
    if (children != null) for (File child : children) remove(child);
    f.delete();
  }

  static void erase(String id) {
    synchronized (imports) {
      eraseEntry(id);
    }
  }

  private static void eraseEntry(String id) {
    if (!id.matches("[0-9a-f-]{36}")) return;
    remove(dir(id));
    prefs
        .edit()
        .remove("name." + id)
        .remove("origin." + id)
        .remove("created." + id)
        .remove("identity." + id)
        .apply();
  }

  static class Tree {
    ContentResolver cr = app.getContentResolver();
    long left = Math.min(root.getUsableSpace() - (120L << 20), 1536L << 20);
    int count;

    void visit(Uri tree, String parent, File dest, int depth) throws Exception {
      if (depth > 12) throw new IOException(AppLanguage.message(R.string.folder_depth));
      Uri list = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent);
      String[] cols = {"document_id", "_display_name", "mime_type"};
      try (Cursor c = cr.query(list, cols, null, null, null)) {
        if (c == null) throw new IOException(AppLanguage.message(R.string.folder_error));
        while (c.moveToNext()) {
          if (++count > 18000) throw new IOException(AppLanguage.message(R.string.too_many_files));
          String id = c.getString(0), s = Pack.key(c.getString(1));
          if (!Pack.safe(s) || s.contains("/") || s.equals(".") || s.isEmpty()) continue;
          File file = new File(dest, s);
          if (DocumentsContract.Document.MIME_TYPE_DIR.equals(c.getString(2))) {
            if (depth == 0
                && !s.matches("materials|models|particles|effects|assets|images|textures|scenes"))
              continue;
            file.mkdirs();
            visit(tree, id, file, depth + 1);
          } else if (s.matches(".*\\.(json|tex|png|jpe?g|webp)") || s.equals("scene.pkg")) {
            Uri u = DocumentsContract.buildDocumentUriUsingTree(tree, id);
            left -= Pack.copy(cr.openInputStream(u), file, left);
          }
        }
      }
    }
  }

  // Mobile packages use relative offsets into one original file. Video playback
  // is bounded to that range; do not create a second unpacked MP4.
  static long[] slice(Pack p, String path) throws Exception {
    Object ref = p.files.get(Pack.key(path));
    if (!(ref instanceof long[]))
      throw new IOException(AppLanguage.message(R.string.incomplete_index));
    long[] range = (long[]) ref;
    return new long[] {p.base + range[0], range[1]};
  }

  static String mobile(Pack p, File dest) throws Exception {
    if (!p.version.startsWith("PKGM"))
      throw new IOException(AppLanguage.message(R.string.unknown_mobile));
    JSONObject meta = p.has("project.json") ? json(p, "project.json") : new JSONObject();
    String path = Pack.key(meta.optString("file", ""));
    if (!p.has(path)) {
      for (String name : p.files.keySet())
        if (name.endsWith(".mp4")) {
          path = name;
          break;
        }
    }
    if (path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".m4v")) {
      long[] range = slice(p, path);
      android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever();
      try {
        m.setDataSource(p.pkg.getFD(), range[0], range[1]);
        if (m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            == null) throw new IOException(AppLanguage.message(R.string.video_unavailable));
      } finally {
        m.release();
      }
      try (DataOutputStream out =
          new DataOutputStream(new FileOutputStream(new File(dest, "movie.range")))) {
        out.writeLong(range[0]);
        out.writeLong(range[1]);
      }
    } else if (p.has("scene.pkg") || path.endsWith(".pkg")) {
      String inner = p.has("scene.pkg") ? "scene.pkg" : path;
      Pack.copy(
          p.stream(inner),
          new File(dest, "scene.pkg"),
          Math.min(dest.getUsableSpace() - (80L << 20), 1536L << 20));
      try (Pack nested = Pack.open(dest)) {
        if (json(nested, sceneFile(nested)).optJSONArray("objects") == null)
          throw new IOException(AppLanguage.message(R.string.empty_nested_scene));
      }
    } else if (p.has("scene.json") || path.endsWith(".json")) {
      if (json(p, sceneFile(p)).optJSONArray("objects") == null)
        throw new IOException(AppLanguage.message(R.string.unsupported_mobile));
    } else if (path.matches(".*\\.(png|jpe?g|webp)")) {
      Pack.copy(p.stream(path), new File(dest, "image.png"), Pack.MAX);
    } else throw new IOException(AppLanguage.message(R.string.no_mobile_content));
    return meta.optString("title", AppLanguage.message(R.string.mobile_title));
  }

  static final class ImportResult {
    final String id;
    final boolean duplicate;

    ImportResult(String id, boolean duplicate) {
      this.id = id;
      this.duplicate = duplicate;
    }
  }

  private static String existing(ImportIdentity incoming, String selected, Uri document)
      throws IOException {
    return existing(incoming, selected, document, null);
  }

  private static String existing(ImportIdentity incoming, String selected, Uri document, String key)
      throws IOException {
    List<String> ids = list();
    ids.sort(Comparator.comparingLong(id -> prefs.getLong("created." + id, 0)));
    if (ids.remove(selected)) ids.add(0, selected);
    for (String id : ids) {
      if (id.equals("master") || id.equals("demo")) continue;
      File dir = dir(id);
      if (!dir.isDirectory()) continue;
      String saved = prefs.getString("identity." + id, null);
      if (document != null || saved == null) {
        try {
          ImportIdentity legacy =
              new ImportIdentity(
                  dir, ImportIdentity.wasFolder(dir, prefs.getString("origin." + id, "")));
          if (legacy.bytes != incoming.bytes || !legacy.paths.equals(incoming.paths)) continue;
          if (saved == null) {
            saved = legacy.key();
            prefs.edit().putString("identity." + id, saved).apply();
          }
        } catch (IOException e) {
          continue;
        }
      }
      if (key == null) {
        if (document == null) key = incoming.key();
        else
          try (InputStream stream = app.getContentResolver().openInputStream(document)) {
            if (stream == null) throw new FileNotFoundException();
            key = incoming.key(stream);
          }
      }
      if (key.equals(saved)) return id;
    }
    return null;
  }

  static ImportResult install(Uri u, boolean folder, boolean shared, String selected)
      throws Exception {
    synchronized (imports) {
      return importSource(u, folder, shared, selected);
    }
  }

  private static ImportResult importSource(Uri u, boolean folder, boolean shared, String selected)
      throws Exception {
    String id = UUID.randomUUID().toString();
    File dest = dir(id);
    dest.mkdirs();
    ContentResolver cr = app.getContentResolver();
    String label = AppLanguage.message(R.string.project_title);
    boolean ok = false;
    try {
      if (folder) {
        String parent = DocumentsContract.getTreeDocumentId(u);
        label = parent.substring(parent.lastIndexOf('/') + 1);
        new Tree().visit(u, parent, dest, 0);
      } else {
        long size = -1;
        try (Cursor c = cr.query(u, null, null, null, null)) {
          if (c != null && c.moveToFirst()) {
            int name = c.getColumnIndex(OpenableColumns.DISPLAY_NAME),
                bytes = c.getColumnIndex(OpenableColumns.SIZE);
            if (name >= 0 && !c.isNull(name)) label = c.getString(name);
            if (bytes >= 0 && !c.isNull(bytes)) size = c.getLong(bytes);
          }
        }
        byte[] head = new byte[12];
        try (DataInputStream in = new DataInputStream(cr.openInputStream(u))) {
          in.readFully(head);
        }
        String path;
        if (head[0] == 80 && head[1] == 75) path = "input.zip";
        else if (head[4] == 'P' && head[5] == 'K' && head[6] == 'G' && head[7] == 'M')
          path = "mobile.mpkg";
        else if (head[4] == 'P' && head[5] == 'K') path = "scene.pkg";
        else if (label.toLowerCase(Locale.ROOT).endsWith(".json"))
          throw new IOException(AppLanguage.message(R.string.select_folder));
        else if (head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p')
          path = "movie.mp4";
        else path = "image.png";
        if (size >= 0) {
          String found = existing(new ImportIdentity(path, size), selected, u);
          if (found != null) return new ImportResult(found, true);
        }
        Pack.copy(
            cr.openInputStream(u),
            new File(dest, path),
            Math.min(dest.getUsableSpace() - (120L << 20), 1536L << 20));
      }
      ImportIdentity identity = new ImportIdentity(dest, folder);
      String key = identity.key();
      String match = existing(identity, selected, null, key);
      if (match != null) return new ImportResult(match, true);
      try (Pack p = Pack.open(dest)) {
        if (new File(dest, "mobile.mpkg").isFile()) {
          label = mobile(p, dest);
        } else if (new File(dest, "image.png").isFile()) {
          BitmapFactory.Options o = new BitmapFactory.Options();
          o.inJustDecodeBounds = true;
          BitmapFactory.decodeFile(new File(dest, "image.png").getPath(), o);
          if (o.outWidth <= 0) throw new IOException(AppLanguage.message(R.string.supported_files));
        } else if (new File(dest, "movie.mp4").isFile()) {
          android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever();
          try {
            m.setDataSource(new File(dest, "movie.mp4").getPath());
            if (m.extractMetadata(18) == null)
              throw new IOException(AppLanguage.message(R.string.no_video));
          } finally {
            m.release();
          }
        } else {
          JSONObject sc = json(p, sceneFile(p));
          if (sc.optJSONArray("objects") == null)
            throw new IOException(AppLanguage.message(R.string.no_objects));
          if (p.has("project.json")) label = json(p, "project.json").optString("title", label);
          else if (label.equalsIgnoreCase("scene.pkg")) {
            String first = "";
            JSONArray a = sc.getJSONArray("objects");
            for (int k = 0; k < a.length(); k++) {
              JSONObject obj = a.optJSONObject(k);
              if (obj == null) continue;
              String path = obj.optString("image", "");
              if (path.isEmpty() || path.contains("/util/")) continue;
              first = obj.optString("name", "");
              if (!first.isEmpty()) break;
            }
            label =
                first.isEmpty()
                    ? AppLanguage.message(R.string.scene_title, id.substring(0, 6))
                    : first;
          }
        }
      }
      if (label == null || label.trim().isEmpty())
        label = AppLanguage.message(R.string.local_scene);
      label = label.replace('\n', ' ').trim();
      prefs
          .edit()
          .putString("identity." + id, key)
          .putString("origin." + id, folder ? "folder" : shared ? "shared" : "file")
          .putLong("created." + id, System.currentTimeMillis())
          .putString("name." + id, label.substring(0, Math.min(label.length(), 90)))
          .apply();
      ok = true;
      return new ImportResult(id, false);
    } finally {
      if (!ok) remove(dest);
    }
  }
}
