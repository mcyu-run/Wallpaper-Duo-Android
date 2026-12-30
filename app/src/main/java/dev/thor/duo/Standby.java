package dev.thor.duo;

import static android.opengl.GLES30.*;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.opengl.GLUtils;
import android.util.Log;
import android.view.PixelCopy;
import java.io.*;
import java.util.concurrent.*;

/** Save a small, already-cropped frame only from an applied wallpaper surface. */
final class Standby {
  private static final ExecutorService writer =
      new ThreadPoolExecutor(
          0,
          1,
          10,
          TimeUnit.SECONDS,
          new ArrayBlockingQueue<>(4),
          r -> new Thread(r, "DuoStillCache"));

  private final File file;
  private final String key;
  final String source;
  final long revision;
  boolean requested;

  Standby(boolean bottom, int w, int h, long revision, String id) {
    this.source = id;
    this.revision = revision;
    String panel = bottom ? "bottom" : "top";
    file = new File(Library.app.getCacheDir(), panel + (w > h ? "-wide" : "-tall") + ".frame");
    key = revision + "/" + id + "/" + w + "/" + h;
  }

  void remember(Hub.Panel panel, Hub hub) {
    requested = true;
    int[] size = Playback.fit(panel.width, panel.height, 480);
    Bitmap image = null;
    try {
      image = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
      Bitmap frame = image;
      PixelCopy.request(
          panel.window,
          frame,
          result -> {
            if (result == PixelCopy.SUCCESS && panel.standby == this && !hub.memory.holding()) {
              try {
                writer.execute(() -> store(frame));
                return;
              } catch (RuntimeException | OutOfMemoryError busy) {
                // A cache miss can always use the built-in still.
              }
            }
            frame.recycle();
          },
          hub.h);
    } catch (RuntimeException | OutOfMemoryError unavailable) {
      if (image != null) image.recycle();
      Log.w("Duo", "Still cache unavailable");
    }
  }

  private void store(Bitmap image) {
    File tmp = new File(file.getPath() + ".tmp");
    try {
      try (DataOutputStream out =
          new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
        out.writeUTF(key);
        if (!image.compress(Bitmap.CompressFormat.JPEG, 88, out)) return;
      }
      if (!tmp.renameTo(file)) Log.w("Duo", "Still cache write failed");
    } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
      // Optional cache. Keep the last complete frame on storage errors.
    } finally {
      image.recycle();
      tmp.delete();
    }
  }

  private Bitmap read() {
    try (DataInputStream in =
        new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
      if (key.equals(in.readUTF())) return BitmapFactory.decodeStream(in);
    } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
      // First launch, cache eviction, or insufficient memory.
    }
    return null;
  }

  static void draw(Hub hub, Standby cached) throws Exception {
    glDisable(GL_BLEND);
    Bitmap frame = cached == null ? null : cached.read();
    if (frame != null) {
      int[] texture = new int[1];
      try {
        Gl g = hub.program("standby");
        g.begin();
        texture[0] = Gl.newTex(GL_TEXTURE_2D, false);
        GLUtils.texImage2D(GL_TEXTURE_2D, 0, frame, 0);
        if (glGetError() == GL_NO_ERROR) {
          Gl.draw();
          return;
        }
      } finally {
        frame.recycle();
        glDeleteTextures(1, texture, 0);
      }
    }
    Gl g = hub.program("idle");
    g.begin();
    glUniform1f(g.u("T"), 0);
    glUniform4f(g.u("crop"), 0, 0, 1280, 720);
    Gl.draw();
  }
}
