package dev.thor.duo;

import static android.opengl.EGL14.*;
import static android.opengl.GLES30.*;
import static dev.thor.duo.Library.*;

import android.opengl.*;
import android.os.*;
import android.util.Log;
import android.view.*;
import java.util.*;

final class Hub {
  interface Callback {
    void report(
        String id, String text, boolean ok, Scene.Entry[] entries, float sourceW, float sourceH);
  }

  static class Panel {
    final boolean lower, preview;
    int displayId;
    boolean visible = true, picker, dirty = true;
    long nextDue, retryAt;
    int failures;
    Surface window;
    boolean ownsWindow, presented;
    Standby standby;
    EGLSurface surface;
    int width, height;
    volatile float spanX = .32f, spanY = .5f;
    String last = "";
    Scene.Status lastStatus;
    Callback cb;

    Panel(boolean bottom, boolean preview, Callback cb) {
      lower = bottom;
      this.preview = preview;
      this.cb = cb;
    }
  }

  static final Hub instance = new Hub();
  final HandlerThread thread = new HandlerThread("DuoGL");
  final Handler h;
  final MemoryWatch memory;
  final Set<Panel> panels = new LinkedHashSet<>();
  final Map<String, Gl> programs = new HashMap<>();
  final Map<String, Scene> scenes = new HashMap<>();
  Config active, draft;
  long tick, frameMs;
  private volatile long lastInput = SystemClock.uptimeMillis();

  void interaction() {
    long now = SystemClock.uptimeMillis(), previous = lastInput;
    lastInput = now;
    if (now - previous > 1000)
      h.post(
          () -> {
            if (active != null
                && active.idleSeconds > 0
                && now - previous >= active.idleSeconds * 1000L) wake();
          });
  }

  EGLDisplay display;
  EGLContext context;
  EGLConfig config;
  EGLSurface off;

  Hub() {
    thread.start();
    h = new Handler(thread.getLooper());
    memory = new MemoryWatch(this, app);
  }

  Gl program(String name) throws Exception {
    Gl p = programs.get(name);
    if (p == null) {
      p = new Gl(name);
      programs.put(name, p);
    }
    return p;
  }

  void initGL() {
    if (context != null) return;
    display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    int[] n = new int[2];
    if (display == EGL_NO_DISPLAY || !eglInitialize(display, n, 0, n, 1))
      throw new IllegalStateException("EGL display " + eglGetError());
    int[] attr = {
      EGL_RENDERABLE_TYPE,
      0x40,
      EGL_SURFACE_TYPE,
      EGL_WINDOW_BIT | EGL_PBUFFER_BIT,
      EGL_RED_SIZE,
      8,
      EGL_GREEN_SIZE,
      8,
      EGL_BLUE_SIZE,
      8,
      EGL_ALPHA_SIZE,
      8,
      EGL_NONE
    };
    EGLConfig[] out = new EGLConfig[1];
    if (!eglChooseConfig(display, attr, 0, out, 0, 1, n, 0) || n[0] == 0)
      throw new IllegalStateException(AppLanguage.message(R.string.need_gles));
    config = out[0];
    context =
        eglCreateContext(
            display,
            config,
            EGL_NO_CONTEXT,
            new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE},
            0);
    if (context == null || context == EGL_NO_CONTEXT)
      throw new IllegalStateException("EGL context " + eglGetError());
    off =
        eglCreatePbufferSurface(
            display, config, new int[] {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE}, 0);
    if (off == null || off == EGL_NO_SURFACE || !eglMakeCurrent(display, off, off, context))
      throw new IllegalStateException("EGL " + eglGetError());
    Log.i("Duo", "GPU " + glGetString(GL_RENDERER));
  }

  void settings(Config c, boolean save) {
    Config v = c.copy();
    h.post(
        () -> {
          draft = v;
          if (save) {
            active = v;
            lastInput = SystemClock.uptimeMillis();
          }
          wake();
        });
  }

  void attach(Panel p, Surface s, boolean release) {
    h.post(
        () -> {
          unlink(p);
          p.window = s;
          p.ownsWindow = release;
          p.presented = false;
          p.failures = 0;
          p.retryAt = 0;
          panels.add(p);
          wake();
        });
  }

  void visible(Panel p, boolean v) {
    h.post(
        () -> {
          if (v && !p.visible && !p.preview && !p.picker) lastInput = SystemClock.uptimeMillis();
          p.visible = v;
          if (!v) p.lastStatus = null;
          wake();
        });
  }

  private void dropSurface(Panel p) {
    if (p.surface != null) {
      eglMakeCurrent(display, off, off, context);
      eglDestroySurface(display, p.surface);
      p.surface = null;
      p.presented = false;
    }
  }

  void unlink(Panel p) {
    panels.remove(p);
    dropSurface(p);
    if (p.window != null && p.ownsWindow) p.window.release();
    p.window = null;
    p.lastStatus = null;
    p.standby = null;
  }

  void detach(Panel p, Runnable r) {
    h.post(
        () -> {
          unlink(p);
          if (r != null) r.run();
          wake();
        });
  }

  void wake() {
    for (Panel p : panels) p.dirty = true;
    h.removeCallbacks(loop);
    h.post(loop);
  }

  final Runnable loop = this::frame;

  private boolean second(Panel p, Config cfg, Screens.Snapshot displays) {
    if (!displays.dual(cfg, p.preview)) return false;
    if (p.preview) return p.lower;
    Screens.Device d = displays.find(cfg.secondaryName);
    return d != null && p.displayId == d.id;
  }

  private void resetGL() {
    // A lost context invalidates all GL names, including other panels' programs.
    for (Scene scene : scenes.values()) scene.release(false);
    scenes.clear();
    programs.clear();
    for (Panel panel : panels) {
      dropSurface(panel);
      panel.dirty = true;
      panel.lastStatus = null;
    }
    if (display != null && display != EGL_NO_DISPLAY) {
      eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
      if (off != null && off != EGL_NO_SURFACE) eglDestroySurface(display, off);
      if (context != null && context != EGL_NO_CONTEXT) eglDestroyContext(display, context);
      eglTerminate(display);
    }
    display = null;
    context = null;
    off = null;
  }

  private void prepareScenes(Screens.Snapshot displays) {
    Set<String> used = new HashSet<>();
    for (Panel p : panels) {
      if (memory.holding() && p.lastStatus != HOLD) p.lastStatus = null;
      if (p.visible && !memory.holding()) {
        Config cfg = p.preview && draft != null ? draft : active;
        used.add(cfg.key(cfg.slot(second(p, cfg, displays))));
      }
    }
    Iterator<Map.Entry<String, Scene>> it = scenes.entrySet().iterator();
    while (it.hasNext()) {
      Map.Entry<String, Scene> e = it.next();
      if (!used.contains(e.getKey())) {
        e.getValue().release();
        it.remove();
      }
    }
    for (String id : used) {
      if (scenes.containsKey(id)) continue;
      Scene scene = new Scene(id);
      if (scene.memoryFailure) {
        memory.protect();
        return;
      }
      scenes.put(id, scene);
    }
  }

  private boolean bind(Panel p) {
    if (p.window == null || !p.window.isValid()) return false;
    if (p.surface == null) {
      p.surface = eglCreateWindowSurface(display, config, p.window, new int[] {EGL_NONE}, 0);
      if (p.surface == null || p.surface == EGL_NO_SURFACE) {
        p.surface = null;
        throw new IllegalStateException("EGL window " + eglGetError());
      }
    }
    if (!eglMakeCurrent(display, p.surface, p.surface, context))
      throw new IllegalStateException("EGL current " + eglGetError());
    int[] wh = new int[2];
    if (!eglQuerySurface(display, p.surface, EGL_WIDTH, wh, 0)
        || !eglQuerySurface(display, p.surface, EGL_HEIGHT, wh, 1)
        || wh[0] < 1
        || wh[1] < 1) throw new IllegalStateException("EGL dimensions " + eglGetError());
    if (p.width != wh[0] || p.height != wh[1]) {
      p.width = wh[0];
      p.height = wh[1];
      p.presented = false;
      p.standby = null;
      Log.i(
          "Duo",
          (p.preview ? "preview " : "wallpaper ")
              + (p.lower ? "bottom " : "top ")
              + p.width
              + "x"
              + p.height);
    }
    return true;
  }

  private void draw(
      Panel p,
      Scene sc,
      Config cfg,
      boolean second,
      PanelLayout layout,
      boolean paired,
      String id,
      float time)
      throws Exception {
    if (!bind(p)) return;
    int w = p.width, height = p.height;
    boolean live = !p.preview && !p.picker;
    if (live
        && (p.standby == null
            || p.standby.revision != cfg.revision
            || !p.standby.source.equals(id))) {
      p.standby = new Standby(p.lower, w, height, cfg.revision, id);
    }

    // Never swap the clear colour while MediaPlayer is still preparing.
    // The compositor keeps the last good buffer even after we free the decoder.
    boolean waiting =
        sc == null || !sc.valid || (sc.video != null && (!sc.ready || !sc.receivedFrame));
    if (waiting) {
      if (!p.presented) {
        glViewport(0, 0, w, height);
        Standby.draw(this, p.standby);
        present(p);
      }
      if (p.cb != null && sc == null && (!id.equals(p.last) || p.lastStatus != HOLD)) {
        p.last = id;
        p.lastStatus = HOLD;
        p.cb.report(id, HOLD.text(), false, new Scene.Entry[0], 0, 0);
      }
      if (sc == null || sc.valid) return;
    } else {
      int vw = w, vh = height;
      if (!p.preview) layout = layout.forSurface(second, w, height);
      else if (p.cb == null) {
        PanelLayout.Panel screen = layout.panel(second);
        float scale = Math.min(w / (float) screen.width, height / (float) screen.height);
        vw = Math.max(1, Math.round(scale * screen.width));
        vh = Math.max(1, Math.round(scale * screen.height));
      }
      glViewport((w - vw) / 2, (height - vh) / 2, vw, vh);
      sc.render(cfg, second, layout, paired, vw, vh, time, this);
      p.spanX = sc.viewX;
      p.spanY = sc.viewY;
      present(p);
      if (live && !p.standby.requested) p.standby.remember(p, this);
    }
    if (p.cb != null && (!p.last.equals(id) || p.lastStatus != sc.report)) {
      p.last = id;
      p.lastStatus = sc.report;
      p.cb.report(id, sc.report.text(), sc.valid, sc.entries(), sc.width, sc.height);
    }
  }

  private static final Scene.Status HOLD = () -> AppLanguage.message(R.string.memory_hold);

  private void present(Panel p) {
    if (!eglSwapBuffers(display, p.surface))
      throw new IllegalStateException("EGL swap " + eglGetError());
    p.presented = true;
  }

  void frame() {
    try {
      renderVisible();
    } catch (RuntimeException | OutOfMemoryError failure) {
      Log.w("Duo", "Recovering renderer", failure);
      if (failure instanceof OutOfMemoryError) memory.protect();
      resetGL();
      h.removeCallbacks(loop);
      h.postDelayed(loop, 2000);
    }
  }

  private final Runnable releaseIdleGL = this::resetGL;

  private void renderVisible() {
    boolean any = false;
    boolean desktop = false;
    for (Panel p : panels) {
      if (!p.visible) continue;
      any = true;
      if (!p.preview && !p.picker) desktop = true;
    }
    memory.visible(any, desktop);
    if (!any && context == null) return;
    if (any) h.removeCallbacks(releaseIdleGL);
    initGL();
    if (!eglMakeCurrent(display, off, off, context))
      throw new IllegalStateException("EGL offscreen " + eglGetError());
    Screens.Snapshot displays = Screens.current;
    if (active == null) active = Config.read();
    prepareScenes(displays);
    if (!any) {
      // Scenes are gone. Keep only the context briefly across surface replacement.
      if (!h.hasCallbacks(releaseIdleGL)) h.postDelayed(releaseIdleGL, 3000);
      return;
    }

    long start = SystemClock.uptimeMillis();
    tick++;
    long nextFrame = Long.MAX_VALUE;
    frameMs = SystemClock.elapsedRealtime();
    float time = (frameMs % 16000) * .00039269908f;
    PanelLayout live = displays.resolve(active);
    PanelLayout editing = draft == null ? live : displays.preview(draft);
    for (Panel p : panels) {
      if (!p.visible) {
        if (memory.holding()) dropSurface(p);
        continue;
      }
      if (p.retryAt > start) {
        nextFrame = Math.min(nextFrame, p.retryAt);
        continue;
      }
      Config cfg = p.preview && draft != null ? draft : active;
      boolean second = second(p, cfg, displays);
      String id = cfg.key(cfg.slot(second));
      Scene sc = memory.holding() ? null : scenes.get(id);
      boolean animated = sc != null && sc.animates(cfg) && (sc.video == null || sc.receivedFrame);
      int rate =
          Playback.rate(
              cfg.fps, cfg.idleSeconds, start - lastInput, p.preview || p.picker, animated);
      if (!p.dirty && (rate == 0 || p.nextDue > start)) {
        if (rate > 0) nextFrame = Math.min(nextFrame, p.nextDue);
        continue;
      }
      try {
        draw(
            p,
            sc,
            cfg,
            second,
            p.preview ? editing : live,
            displays.dual(cfg, p.preview),
            id,
            time);
        p.dirty = false;
        p.failures = 0;
        if (rate > 0) {
          p.nextDue = start + Math.round(1000f / rate);
          nextFrame = Math.min(nextFrame, p.nextDue);
        }
      } catch (Exception failure) {
        // Retry this panel only. A lost context will also fail the offscreen bind.
        if (p.failures == 0) Log.w("Duo", "Display " + p.displayId + " draw failed", failure);
        dropSurface(p);
        p.dirty = true;
        p.retryAt = start + (500L << Math.min(4, p.failures++));
        nextFrame = Math.min(nextFrame, p.retryAt);
        if (p.cb != null && p.failures == 1) {
          p.lastStatus = null;
          p.cb.report(
              id,
              AppLanguage.message(R.string.render_error, failure.getMessage()),
              false,
              new Scene.Entry[0],
              0,
              0);
        }
      }
    }
    if (nextFrame != Long.MAX_VALUE && !h.hasCallbacks(loop))
      h.postAtTime(loop, Math.max(nextFrame, SystemClock.uptimeMillis() + 1));
  }
}
