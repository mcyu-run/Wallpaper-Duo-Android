package dev.thor.duo;

import static android.opengl.EGL14.*;
import static android.opengl.GLES30.*;
import static dev.thor.duo.Library.*;

import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.util.*;

final class FrameStore {
  interface Callback {
    void finished(String id);
  }

  // Capture the source before per-display crops. The GL thread owns the last
  // decoded texture and clock, so the entire pair comes from one instant.
  static void capture(Config editor, int slot, Callback cb) {
    Config snapshot = editor.copy();
    Hub hub = Hub.instance;
    hub.h.post(
        () -> {
          try {
            Scene scene = hub.scenes.get(snapshot.key(slot));
            if (scene == null
                || !scene.valid
                || (scene.video != null && (!scene.ready || !scene.latchedFrame)))
              throw new IOException("No frame");
            Bitmap b = render(hub, scene, snapshot);
            new Thread(
                    () -> {
                      String key = "frame-" + UUID.randomUUID();
                      File folder = dir(key);
                      boolean success = false;
                      try {
                        if (!folder.mkdir()) throw new IOException();
                        try (FileOutputStream out =
                            new FileOutputStream(new File(folder, "image.png"))) {
                          if (!b.compress(Bitmap.CompressFormat.PNG, 100, out))
                            throw new IOException();
                        }
                        success = true;
                      } catch (Exception | OutOfMemoryError e) {
                        remove(folder);
                      } finally {
                        b.recycle();
                      }
                      cb.finished(success ? key : null);
                    },
                    "DuoStill")
                .start();
          } catch (Exception | OutOfMemoryError ex) {
            android.util.Log.w("Duo", "Capture failed", ex);
            cb.finished(null);
          }
        });
  }

  private static Bitmap render(Hub hub, Scene scene, Config cfg) throws Exception {
    if (!eglMakeCurrent(hub.display, hub.off, hub.off, hub.context))
      throw new IOException("GL context");
    int[] fit = Playback.fit((int) scene.width, (int) scene.height, 2304);
    int w = fit[0], h = fit[1];
    int[] fbo = new int[1], rb = new int[1];
    glGenFramebuffers(1, fbo, 0);
    glGenRenderbuffers(1, rb, 0);
    try {
      glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]);
      glBindRenderbuffer(GL_RENDERBUFFER, rb[0]);
      glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, w, h);
      glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, rb[0]);
      if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE)
        throw new IOException("Framebuffer");
      glViewport(0, 0, w, h);
      cfg.linked = false;
      Arrays.fill(cfg.zoom, 100);
      Arrays.fill(cfg.x, 0);
      Arrays.fill(cfg.y, 0);
      PanelLayout.Panel p = new PanelLayout.Panel(w, h, 6f);
      scene.render(
          cfg,
          false,
          new PanelLayout(p, p, false, false, 0),
          false,
          w,
          h,
          (hub.frameMs % 16000) * .00039269908f,
          hub);
      ByteBuffer pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
      glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
      if (glGetError() != GL_NO_ERROR) throw new IOException("Read frame");
      IntBuffer data = pixels.asIntBuffer();
      int[] row = new int[w];
      Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
      for (int y = h - 1; y >= 0; y--) {
        data.get(row);
        for (int i = 0; i < w; i++) {
          int c = row[i];
          row[i] = 0xff000000 | ((c & 255) << 16) | (c & 0xff00) | ((c >>> 16) & 255);
        }
        b.setPixels(row, 0, w, 0, y, w, 1);
      }
      return b;
    } finally {
      glBindFramebuffer(GL_FRAMEBUFFER, 0);
      glBindRenderbuffer(GL_RENDERBUFFER, 0);
      glDeleteFramebuffers(1, fbo, 0);
      glDeleteRenderbuffers(1, rb, 0);
    }
  }

  static void discardUnused(String key, Config current) {
    if (key == null
        || !key.matches("frame-[a-f0-9-]{36}")
        || Arrays.asList(current.still).contains(key)
        || Arrays.asList(Config.read().still).contains(key)) return;
    remove(dir(key));
  }

  static Bitmap primary(Config cfg) throws IOException {
    String key = cfg.still[cfg.slot(false)];
    if (key.isEmpty()) throw new IOException();
    Bitmap b = BitmapFactory.decodeFile(new File(dir(key), "image.png").getPath());
    if (b == null) throw new IOException();
    PanelLayout layout = Screens.current.resolve(cfg);
    boolean paired = Screens.current.dual(cfg, false);
    int i = layout.cropIndex(cfg.slot(false), paired), n = layout.cropIndex(3, paired);
    PanelLayout.Crop c = new PanelLayout.Crop();
    layout.frame(
        c,
        false,
        cfg.linked && paired,
        b.getWidth(),
        b.getHeight(),
        cfg.zoom[i] * .01f,
        cfg.x[i] / 1024f,
        cfg.y[i] / 1024f,
        cfg.zoom[n] * .01f,
        cfg.x[n] / 1024f,
        cfg.y[n] / 1024f);
    c.cover(Screens.current.primary.panel.width, Screens.current.primary.panel.height);
    int w = Math.max(1, Math.min(b.getWidth(), Math.round(c.width))),
        h = Math.max(1, Math.min(b.getHeight(), Math.round(c.height)));
    int left = Math.max(0, Math.min(b.getWidth() - w, Math.round(c.x - w * .5f)));
    int top = Math.max(0, Math.min(b.getHeight() - h, Math.round(b.getHeight() - c.y - h * .5f)));
    Bitmap cropped = Bitmap.createBitmap(b, left, top, w, h);
    if (cropped != b) b.recycle();
    return cropped;
  }
}
