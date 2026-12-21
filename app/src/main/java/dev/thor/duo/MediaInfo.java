package dev.thor.duo;

import static dev.thor.duo.Library.*;

import android.content.Context;
import android.graphics.*;
import android.media.MediaMetadataRetriever;
import android.text.format.Formatter;
import java.io.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Describes the original import, even when the active variant is a still or a copy. */
final class MediaInfo {
  static final int VIDEO = 1, SCENE = 2, IMAGE = 3;
  static final int[] TYPES = {
    R.string.lib_all, R.string.lib_video, R.string.lib_scene, R.string.lib_image
  };

  final String id, name;
  int type, origin;
  long size, local, copy;
  String format = "";

  MediaInfo(String id) {
    this.id = id;
    name = title(id);
  }

  void read(Context c) {
    File folder = dir(id);
    File mobile = new File(folder, "mobile.mpkg"),
        archive = new File(folder, "input.zip"),
        video = new File(folder, "movie.mp4"),
        pic = new File(folder, "image.png"),
        pkg = new File(folder, "scene.pkg");
    String entry = prefs.getString("origin." + id, "");
    boolean builtin = id.equals("master") || id.equals("demo");
    type = VideoCopy.video(id) ? VIDEO : pic.isFile() && !pkg.isFile() ? IMAGE : SCENE;
    if (builtin) origin = R.string.lib_builtin;
    else if (mobile.isFile() || type == SCENE)
      origin =
          entry.equals("shared")
              ? R.string.lib_we_share
              : entry.isEmpty() ? R.string.lib_we : R.string.lib_we_file;
    else
      origin =
          entry.equals("shared")
              ? R.string.lib_share
              : entry.isEmpty() ? R.string.lib_old : R.string.lib_local;
    copy = VideoCopy.file(id).length();
    local = total(folder);
    if (builtin) {
      if (id.equals("demo") && !hasDemo) format = c.getString(R.string.lib_gradient);
      else {
        String file = id.equals("demo") ? "scene.pkg" : "master.mp4";
        format = id.equals("demo") ? "PKG" : "MP4";
        try (ZipFile z = new ZipFile(app.getApplicationInfo().sourceDir)) {
          size = z.getEntry("assets/" + file).getSize();
        } catch (Exception ignored) {
        }
      }
    } else if (mobile.isFile()) {
      format = "MPKG";
      size = mobile.length();
    } else if (archive.isFile()) {
      format = "ZIP";
      size = archive.length();
    } else if (entry.equals("folder")
        || (!pkg.isFile() && type == SCENE)
        || (entry.isEmpty() && pkg.isFile() && new File(folder, "project.json").isFile())) {
      format = c.getString(R.string.lib_folder);
      size = local - copy;
    } else if (pkg.isFile()) {
      format = "PKG";
      size = pkg.length();
    } else if (video.isFile()) {
      format = "MP4";
      size = video.length();
    } else {
      BitmapFactory.Options bounds = new BitmapFactory.Options();
      bounds.inJustDecodeBounds = true;
      BitmapFactory.decodeFile(pic.getPath(), bounds);
      format =
          bounds.outMimeType == null
              ? "IMG"
              : bounds.outMimeType.replace("image/", "").toUpperCase(Locale.ROOT);
      size = pic.length();
    }

    if (builtin) local += size;
  }

  static long total(File f) {
    if (!f.isDirectory()) return f.length();
    File[] list = f.listFiles();
    long n = 0;
    if (list != null) for (File x : list) if (!x.getName().equals("video.partial")) n += total(x);
    return n;
  }

  String size(Context c) {
    return size > 0
        ? Formatter.formatShortFileSize(c, size)
        : c.getString(R.string.lib_builtin_size);
  }

  static Bitmap sampled(byte[] bytes, File f) {
    BitmapFactory.Options o = new BitmapFactory.Options();
    o.inJustDecodeBounds = true;
    if (f != null) BitmapFactory.decodeFile(f.getPath(), o);
    else BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
    if (o.outWidth < 1 || o.outHeight < 1) return null;
    o.inSampleSize = 1;
    while (Math.max(o.outWidth, o.outHeight) / o.inSampleSize > 400) o.inSampleSize *= 2;
    o.inJustDecodeBounds = false;
    return f != null
        ? BitmapFactory.decodeFile(f.getPath(), o)
        : BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
  }

  Bitmap preview(Pack p) throws Exception {
    String declared =
        p.has("project.json") ? Pack.key(json(p, "project.json").optString("preview", "")) : "";
    for (String file :
        new String[] {
          declared, "preview.jpg", "preview.jpeg", "preview.png", "preview.webp", "preview.gif"
        }) {
      if (!file.isEmpty() && p.has(file)) {
        Bitmap thumb = sampled(p.read(file, 5 << 20), null);
        if (thumb != null) return thumb;
      }
    }
    return null;
  }

  Bitmap thumbnail() {
    Bitmap thumb = null;
    try {
      if (type == VIDEO) {
        try (MediaMetadataRetriever retriever = new MediaMetadataRetriever()) {
          VideoCopy.open(id, retriever::setDataSource);
          int w =
              Integer.parseInt(
                  retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
          int h =
              Integer.parseInt(
                  retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
          int[] fit = Playback.fit(w, h, 320);
          thumb =
              retriever.getScaledFrameAtTime(
                  0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, fit[0], fit[1]);
        }
      } else if (type == IMAGE) thumb = sampled(null, new File(dir(id), "image.png"));
      else if (!id.equals("demo") || hasDemo) {
        File f = dir(id);
        for (String ext : new String[] {"jpg", "png", "jpeg", "webp", "gif"}) {
          File p = new File(f, "preview." + ext);
          if (p.isFile()) {
            thumb = sampled(null, p);
            if (thumb != null) return thumb;
          }
        }
        if (!f.isDirectory()) return null;
        File mobile = new File(f, "mobile.mpkg");
        if (mobile.isFile() && new File(f, "scene.pkg").isFile()) {
          try (Pack p = new Pack()) {
            p.readPkg(mobile);
            thumb = preview(p);
            if (thumb != null) return thumb;
          }
        }
        try (Pack p = Pack.open(f)) {
          thumb = preview(p);
        }
      }
    } catch (Exception | OutOfMemoryError ignored) {
    }
    return thumb;
  }

  boolean matches(Context c, int kind, String query) {
    if (kind != 0 && type != kind) return false;
    return (name + " " + format + " " + c.getString(origin) + " " + c.getString(TYPES[type]))
        .toLowerCase(Locale.ROOT)
        .contains(query.trim().toLowerCase(Locale.ROOT));
  }
}
