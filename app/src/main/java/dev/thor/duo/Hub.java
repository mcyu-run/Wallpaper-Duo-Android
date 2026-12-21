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
    long nextDue;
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
    if (display != null && context != null && context != EGL_NO_CONTEXT) return;
    display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    int[] n = new int[2];
    eglInitialize(display, n, 0, n, 1);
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
    off =
        eglCreatePbufferSurface(
            display, config, new int[] {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE}, 0);
    if (!eglMakeCurrent(display, off, off, context))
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
          try {
            initGL();
            unlink(p);
            if (!s.isValid()) return;
            p.surface = eglCreateWindowSurface(display, config, s, new int[] {EGL_NONE}, 0);
            if (p.surface == null || p.surface == EGL_NO_SURFACE) {
              p.surface = null;
              throw new IllegalStateException(
                  AppLanguage.message(R.string.surface_error, eglGetError()));
            }
            panels.add(p);
            p.last = "";
            wake();
          } catch (Exception e) {
            Log.e("Duo", "attach", e);
            if (p.cb != null) p.cb.report("", e.toString(), false, new Scene.Entry[0], 0, 0);
          } finally {
            if (release) s.release();
          }
        });
  }

  void visible(Panel p, boolean v) {
    h.post(
        () -> {
          if (v && !p.visible && !p.preview && !p.picker) lastInput = SystemClock.uptimeMillis();
          p.visible = v;
          wake();
        });
  }

  void unlink(Panel p) {
    panels.remove(p);
    if (p.surface != null) {
      eglMakeCurrent(display, off, off, context);
      eglDestroySurface(display, p.surface);
      p.surface = null;
    }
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

  void frame() {
    Screens.Snapshot displays = Screens.current;
    long start = SystemClock.uptimeMillis();
    tick++;
    long nextFrame = Long.MAX_VALUE;
    if (active == null) active = Config.read();
    Set<String> used = new HashSet<>();
    for (Panel p : panels)
      if (p.visible) {
        Config cfg = p.preview && draft != null ? draft : active;
        used.add(cfg.key(cfg.slot(second(p, cfg, displays))));
      }
    if (display == null) return;
    if (!eglMakeCurrent(display, off, off, context)) return;
    Iterator<Map.Entry<String, Scene>> it = scenes.entrySet().iterator();
    while (it.hasNext()) {
      Map.Entry<String, Scene> e = it.next();
      if (!used.contains(e.getKey())) {
        e.getValue().release();
        it.remove();
      }
    }
    for (String id : used) if (!scenes.containsKey(id)) scenes.put(id, new Scene(id));
    frameMs = SystemClock.elapsedRealtime();
    float time = (frameMs % 16000) * .00039269908f;
    PanelLayout live = displays.resolve(active);
    PanelLayout editing = draft == null ? live : displays.preview(draft);
    for (Panel p : panels) {
      if (!p.visible || p.surface == null) continue;
      Config cfg = p.preview && draft != null ? draft : active;
      boolean second = second(p, cfg, displays);
      String id = cfg.key(cfg.slot(second));
      Scene sc = scenes.get(id);
      if (sc == null) continue;
      int rate =
          Playback.rate(
              cfg.fps, cfg.idleSeconds, start - lastInput, p.preview || p.picker, sc.animates(cfg));
      if (!p.dirty && (rate == 0 || p.nextDue > start)) {
        if (rate > 0) nextFrame = Math.min(nextFrame, p.nextDue);
        continue;
      }
      p.nextDue = start + Math.round(1000f / Math.max(1, rate));
      if (rate > 0) nextFrame = Math.min(nextFrame, p.nextDue);
      try {
        if (!eglMakeCurrent(display, p.surface, p.surface, context)) continue;
        int[] wh = new int[2];
        eglQuerySurface(display, p.surface, EGL_WIDTH, wh, 0);
        eglQuerySurface(display, p.surface, EGL_HEIGHT, wh, 1);
        int w = wh[0], h = wh[1];
        if (w < 1 || h < 1) continue;
        if (p.width != w || p.height != h) {
          p.width = w;
          p.height = h;
          Log.i(
              "Duo",
              (p.preview ? "preview " : "wallpaper ")
                  + (p.lower ? "bottom " : "top ")
                  + w
                  + "x"
                  + h);
        }
        PanelLayout layout = p.preview ? editing : live.forSurface(second, w, h);
        int vw = w, vh = h;
        if (p.preview && p.cb == null) {
          // Full-screen previews may simulate an orientation that differs from
          // the device. Show the complete crop with unobtrusive letterboxing.
          PanelLayout.Panel screen = layout.panel(second);
          float scale = Math.min(w / (float) screen.width, h / (float) screen.height);
          vw = Math.max(1, Math.round(scale * screen.width));
          vh = Math.max(1, Math.round(scale * screen.height));
        }
        glViewport((w - vw) / 2, (h - vh) / 2, vw, vh);
        boolean paired = displays.dual(cfg, p.preview);
        sc.render(cfg, second, layout, paired, vw, vh, time, this);
        p.spanX = sc.viewX;
        p.spanY = sc.viewY;
        if (!eglSwapBuffers(display, p.surface))
          throw new IllegalStateException("EGL swap " + eglGetError());
        p.dirty = false;
        if (p.cb != null
            && (sc.video == null || sc.latchedFrame || !sc.valid)
            && (!p.last.equals(id) || p.lastStatus != sc.report)) {
          p.last = id;
          p.lastStatus = sc.report;
          p.cb.report(id, sc.report.text(), sc.valid, sc.entries(), sc.width, sc.height);
        }
      } catch (Exception e) {
        Log.e("Duo", "draw", e);
        p.visible = false;
        wake();
        if (p.cb != null)
          p.cb.report(
              id,
              AppLanguage.message(R.string.render_error, e.getMessage()),
              false,
              new Scene.Entry[0],
              0,
              0);
      }
    }
    if (nextFrame != Long.MAX_VALUE)
      h.postAtTime(loop, Math.max(nextFrame, SystemClock.uptimeMillis() + 1));
  }
}
