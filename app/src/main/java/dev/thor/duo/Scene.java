package dev.thor.duo;

import static android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES;
import static android.opengl.GLES30.*;
import static dev.thor.duo.Library.*;

import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.opengl.GLUtils;
import android.util.Log;
import android.view.Surface;
import java.io.*;
import java.nio.*;
import java.util.*;
import org.json.*;

final class Scene {
  static final String[] auraNames = {
    "M0", "M1", "M2", "M3", "M3B", "M5", "M4", "M1.Shadow", "M1.Shadow2", "M3B.Shadow"
  };
  static final String[] uniforms = {
    "tex0",
    "body",
    "face",
    "hair",
    "backHair",
    "leftArm",
    "rightArm",
    "shade",
    "shade2",
    "hairShade",
    "noiseTex"
  };

  static class Img {
    int tex, w, h;
    Sheet sheet;
    float uMax = 1, vMax = 1;
  }

  static final float[] UNIT = {1, 0, 0, 0, 1, 0, 0, 0, 1};

  static final class Entry {
    final String key, name;
    final int kind;

    Entry(String source, int index, JSONObject o, int kind) {
      key = source + ":" + index;
      this.kind = kind;
      String title = o.optString("name", "").trim();
      if (title.length() > 70) title = title.substring(0, 70) + "…";
      name = (index + 1) + "  " + title;
    }

    String label(android.content.Context context) {
      return name + "  ·  " + context.getString(kind);
    }
  }

  Entry[] entries() {
    if (custom || !valid || layers.isEmpty() || layers.get(0).entry == null) return new Entry[0];
    Entry[] result = new Entry[layers.size()];
    for (int i = 0; i < result.length; i++) result[i] = layers.get(i).entry;
    return result;
  }

  static boolean enabled(JSONObject o) {
    return !val(o, "visible", "true").matches("(?i)false|0");
  }

  static class Layer {
    Entry entry;
    SceneEffects sprite;
    Puppet puppet;
    boolean hologram;
    float x,
        y,
        w,
        h,
        a = 1,
        b,
        c,
        d = 1,
        alpha = 1,
        r = 1,
        g = 1,
        blue = 1,
        wave,
        shake,
        glow,
        depth;
    boolean add, visible = true;
    Img img;
  }

  final List<Layer> layers = new ArrayList<>();
  final Map<String, Img> bitmaps = new HashMap<>();
  final List<Integer> tex = new ArrayList<>();
  int[] aura = new int[11];
  boolean custom, idle, valid, staticImage;

  boolean animates(Config cfg) {
    return valid && (video != null || (!staticImage && cfg.motion));
  }

  // Resolve the active language when a new preview attaches, even when the
  // wallpaper is still using the same decoder and textures.
  interface Status {
    String text();
  }

  Status report = () -> "";
  float width = 1920, height = 1080;
  float[] clear = {.03f, .04f, .07f};
  int budget = 24_000_000;
  MediaPlayer video;
  SurfaceTexture frames;
  volatile boolean ready;
  boolean receivedFrame, latchedFrame;
  boolean memoryFailure;
  int external;
  long lastTex = -1;
  final float[] transform = new float[16];

  Scene(String id) {
    try {
      if (id.startsWith("copy:")) {
        movie(VideoCopy.file(id.substring(5)));
        report = () -> AppLanguage.message(R.string.copy_status);
        valid = true;
        return;
      }
      if (id.equals("master")) {
        movie(null);
        report = () -> AppLanguage.message(R.string.movie_status);
        valid = true;
        return;
      }
      File dir = source(id);
      if (new File(dir, "movie.range").isFile()) {
        movie(new File(dir, "mobile.mpkg"));
        report = () -> AppLanguage.message(R.string.mobile_status);
        valid = true;
        return;
      }
      if (new File(dir, "movie.mp4").isFile()) {
        movie(new File(dir, "movie.mp4"));
        report = () -> AppLanguage.message(R.string.mp4_status);
        valid = true;
        return;
      }
      try (Pack p = Pack.open(dir)) {
        if (new File(dir, "image.png").isFile() && !p.has("scene.json")) {
          Layer l = new Layer();
          staticImage = true;
          l.img = load(p, "image.png");
          width = l.w = l.img.w;
          height = l.h = l.img.h;
          l.x = width / 2;
          l.y = height / 2;
          layers.add(l);
          report = () -> AppLanguage.message(R.string.image_status, (int) width, (int) height);
          valid = true;
          return;
        }
        if (p.pkg == null && id.equals("demo") && !p.has("project.json")) {
          idle = true;
          valid = true;
          report = () -> AppLanguage.message(R.string.gradient_status);
          return;
        }
        parse(id, p, json(p, sceneFile(p)));
        valid = true;
      }
    } catch (Exception | OutOfMemoryError ex) {
      memoryFailure = ex instanceof OutOfMemoryError;
      report = () -> AppLanguage.message(R.string.load_failed, ex.getMessage());
      Log.e("Duo", "scene", ex);
      idle = true;
      release();
    }
  }

  void movie(File f) throws Exception {
    external = Gl.newTex(GL_TEXTURE_EXTERNAL_OES, false);
    tex.add(external);
    frames = new SurfaceTexture(external);
    frames.setOnFrameAvailableListener(
        st -> {
          if (frames != st || receivedFrame) return;
          receivedFrame = true;
          Hub.instance.wake();
        },
        Hub.instance.h);
    video = new MediaPlayer();
    if (f == null) {
      try (android.content.res.AssetFileDescriptor fd = app.getAssets().openFd("master.mp4")) {
        video.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
      }
    } else if (f.getName().equals("mobile.mpkg")) {
      try (FileInputStream in = new FileInputStream(f);
          DataInputStream limits =
              new DataInputStream(
                  new FileInputStream(new File(f.getParentFile(), "movie.range")))) {
        long off = limits.readLong(), size = limits.readLong();
        video.setDataSource(in.getFD(), off, size);
      }
    } else video.setDataSource(f.getPath());
    video.setLooping(true);
    video.setVolume(0, 0);
    Surface s = new Surface(frames);
    try {
      video.setSurface(s);
    } finally {
      s.release();
    }
    video.setOnPreparedListener(
        mp -> {
          if (video != mp) return;
          width = Math.max(1, mp.getVideoWidth());
          height = Math.max(1, mp.getVideoHeight());
          boolean proxy = f != null && f.getName().equals("small.mp4");
          report =
              () ->
                  (int) width
                      + " × "
                      + (int) height
                      + " · "
                      + AppLanguage.message(proxy ? R.string.copy_status : R.string.mp4_status);
          try {
            mp.start();
            ready = true;
          } catch (IllegalStateException failure) {
            valid = false;
            report = () -> AppLanguage.message(R.string.playback_failed, -1);
            release();
          }
          Hub.instance.wake();
        });
    video.setOnErrorListener(
        (mp, a, b) -> {
          if (video != mp) return true;
          valid = false;
          ready = false;
          report = () -> AppLanguage.message(R.string.playback_failed, a);
          release();
          if (a == MediaPlayer.MEDIA_ERROR_SERVER_DIED) Hub.instance.memory.protect();
          Hub.instance.wake();
          return true;
        });
    video.prepareAsync();
  }

  void release() {
    release(true);
  }

  void release(boolean current) {
    if (video != null) {
      MediaPlayer player = video;
      video = null;
      player.release();
    }
    if (frames != null) {
      frames.release();
      frames = null;
    }
    if (current) {
      int[] texture = new int[1];
      for (int id : tex) {
        texture[0] = id;
        glDeleteTextures(1, texture, 0);
      }
    }
    tex.clear();
    bitmaps.clear();
    layers.clear();
  }

  Img load(Pack p, String name) throws Exception {
    name = Pack.key(name);
    if (bitmaps.containsKey(name)) return bitmaps.get(name);
    if (budget < 64000) throw new IOException(AppLanguage.message(R.string.texture_budget));
    Tex t = new Tex(p, name, Math.min(budget, 5_500_000));
    Img img = new Img();
    img.w = t.width;
    img.h = t.height;
    img.uMax = t.uMax;
    img.vMax = t.vMax;
    img.sheet = t.sheet;
    if (img.sheet != null) {
      img.w = img.sheet.w;
      img.h = img.sheet.h;
    }
    int cost =
        t.etc2 == null ? t.bitmap.getWidth() * t.bitmap.getHeight() : (t.etc2.remaining() + 3) / 4;
    try {
      if (cost > budget) throw new IOException(AppLanguage.message(R.string.texture_limit));
      img.tex = Gl.newTex(GL_TEXTURE_2D, false);
      tex.add(img.tex);
      if (t.etc2 != null) {
        int[] maximum = {0};
        glGetIntegerv(GL_MAX_TEXTURE_SIZE, maximum, 0);
        if (t.encodedW > maximum[0] || t.encodedH > maximum[0])
          throw new IOException(AppLanguage.message(R.string.etc_limit));
        glCompressedTexImage2D(
            GL_TEXTURE_2D,
            0,
            GL_COMPRESSED_RGBA8_ETC2_EAC,
            t.encodedW,
            t.encodedH,
            0,
            t.etc2.remaining(),
            t.etc2);
      } else GLUtils.texImage2D(GL_TEXTURE_2D, 0, t.bitmap, 0);
      int err = glGetError();
      if (err == GL_OUT_OF_MEMORY) throw new OutOfMemoryError("Texture upload");
      if (err != GL_NO_ERROR)
        throw new IOException(
            AppLanguage.message(R.string.upload_failed, Integer.toHexString(err)));
      budget -= cost;
    } catch (Exception failure) {
      if (img.tex != 0) {
        tex.remove(Integer.valueOf(img.tex));
        glDeleteTextures(1, new int[] {img.tex}, 0);
      }
      throw failure;
    } finally {
      if (t.bitmap != null) t.bitmap.recycle();
    }
    bitmaps.put(name, img);
    return img;
  }

  static String path(Pack p, String base) {
    String s = Pack.key(base);
    for (String prefix : new String[] {"", "materials/"}) {
      for (String ext : new String[] {"", ".tex", ".png", ".jpg", ".jpeg", ".webp"})
        if (p.has(prefix + s + ext)) return prefix + s + ext;
    }
    return null;
  }

  static String val(JSONObject o, String key, String def) {
    if (o == null) return def;
    Object z = o.opt(key);
    if (z instanceof JSONObject) z = ((JSONObject) z).opt("value");
    return z == null || z == JSONObject.NULL ? def : z.toString();
  }

  static float[] vec(JSONObject o, String k, float... v) {
    String[] t = val(o, k, "").trim().split("[,\\s]+");
    for (int n = 0; n < Math.min(t.length, v.length); n++)
      try {
        float f = Float.parseFloat(t[n]);
        if (Float.isFinite(f)) v[n] = f;
      } catch (Exception ignored) {
      }
    return v;
  }

  Layer project(JSONObject o, Map<Integer, JSONObject> index, int limit) {
    Layer l = new Layer();
    float[] pos = vec(o, "origin", 0, 0),
        scale = vec(o, "scale", 1, 1),
        size = vec(o, "size", 0, 0);
    double r = Math.toRadians(vec(o, "angles", 0, 0, 0)[2]);
    float cs = (float) Math.cos(r), sn = (float) Math.sin(r);
    l.x = pos[0];
    l.y = pos[1];
    l.w = size[0];
    l.h = size[1];
    l.a = cs * scale[0];
    l.b = sn * scale[0];
    l.c = -sn * scale[1];
    l.d = cs * scale[1];
    l.visible = enabled(o);
    l.alpha = vec(o, "alpha", 1)[0];
    // Use the resting state for mouse-over highlights on a touch wallpaper.
    JSONObject alpha = o.optJSONObject("alpha");
    if (alpha != null) {
      String ref = alpha.optString("script", "").replace(" ", "");
      if (ref.contains("mouseOver=0;")
          && (ref.contains("value=mouseOver;") || ref.contains("returnmouseOver;"))) l.alpha = 0;
    }
    float[] col = vec(o, "color", 1, 1, 1);
    l.r = col[0];
    l.g = col[1];
    l.blue = col[2];
    l.depth = vec(o, "parallaxDepth", 0)[0];
    JSONObject parent = index.get(o.optInt("parent", -1));
    if (parent != null && limit > 0) {
      Layer m = project(parent, index, limit - 1);
      l.visible &= m.visible;
      l.alpha *= m.alpha;
      float x = m.a * l.x + m.c * l.y + m.x, y = m.b * l.x + m.d * l.y + m.y;
      float a = m.a * l.a + m.c * l.b,
          b = m.b * l.a + m.d * l.b,
          c = m.a * l.c + m.c * l.d,
          d = m.b * l.c + m.d * l.d;
      l.x = x;
      l.y = y;
      l.a = a;
      l.b = b;
      l.c = c;
      l.d = d;
    }
    return l;
  }

  void parse(String sourceId, Pack p, JSONObject root) throws Exception {
    JSONObject gen = root.optJSONObject("general");
    JSONObject proj = gen == null ? null : gen.optJSONObject("orthogonalprojection");
    if (proj != null) {
      width = Math.max(1, proj.optInt("width", 1920));
      height = Math.max(1, proj.optInt("height", 1080));
    }
    clear = vec(gen, "clearcolor", .03f, .04f, .07f);
    JSONArray objects = root.getJSONArray("objects");
    if (objects.length() > 4000) throw new IOException(AppLanguage.message(R.string.layer_limit));
    Map<Integer, JSONObject> index = new HashMap<>();
    for (int i = 0; i < objects.length(); i++) {
      JSONObject o = objects.optJSONObject(i);
      if (o != null && o.has("id")) index.put(o.optInt("id"), o);
    }
    Map<String, Puppet> meshes = new HashMap<>();
    int meshBudget = 24 << 20;
    int missed = 0, effects = 0, other = 0, capacity = 1000, images = 0, approximated = 0;
    String reason = null;
    for (int i = 0; i < objects.length(); i++) {
      JSONObject o = objects.optJSONObject(i);
      if (o == null) continue;
      if (!o.has("image") && !o.has("particle") && !o.has("text") && !o.has("model")) continue;
      Layer l = project(o, index, 12);
      if (!l.visible || l.alpha <= 0) continue;
      JSONArray fx = o.optJSONArray("effects");
      if (fx != null)
        for (int j = 0; j < fx.length(); j++) {
          JSONObject f = fx.optJSONObject(j);
          if (f != null && enabled(f)) effects++;
        }
      if (layers.size() >= 180) {
        missed++;
        continue;
      }
      String name = val(o, "image", "");
      try {
        if (o.has("particle") || name.contains("/util/")) {
          if (o.has("particle")) l.sprite = SceneEffects.particle(p, o, l, capacity);
          else if (name.endsWith("/composelayer.json") && l.w > 0 && l.h > 0)
            l.sprite = SceneEffects.ring(fx, l);
          if (l.sprite == null) {
            other++;
            continue;
          }
          capacity -= l.sprite.count;
          l.entry =
              new Entry(
                  sourceId,
                  i,
                  o,
                  l.sprite.kind == SceneEffects.RING
                      ? R.string.layer_ring
                      : R.string.layer_particle);
          layers.add(l);
          approximated++;
          continue;
        }
        if (!o.has("image")) {
          other++;
          continue;
        }
        String texture = null;
        if (name.toLowerCase(Locale.ROOT).endsWith(".json")) {
          JSONObject model = json(p, name);
          String file = model.optString("puppet", "");
          if (!file.isEmpty() && p.has(file)) {
            JSONArray anim = o.optJSONArray("animationlayers");
            String key = Puppet.cacheKey(file, anim);
            if (!meshes.containsKey(key) && meshBudget > 0 && meshes.size() < 16) {
              try {
                byte[] raw = p.read(file, Math.min(meshBudget, 12 << 20));
                meshBudget -= raw.length;
                meshes.put(key, new Puppet(raw, anim));
              } catch (IOException | RuntimeException badModel) {
                meshes.put(key, null);
                Log.w("Duo", "Unsupported puppet layout, using flat texture: " + badModel);
              }
            }
            l.puppet = meshes.get(key);
          }
          JSONObject mat = json(p, model.getString("material"));
          JSONObject pass = mat.getJSONArray("passes").getJSONObject(0);
          texture = path(p, pass.getJSONArray("textures").getString(0));
          l.add = pass.optString("blending").toLowerCase(Locale.ROOT).contains("add");
        } else texture = path(p, name);
        if (texture == null) {
          missed++;
          continue;
        }
        l.img = load(p, texture);
        if (l.w <= 0) l.w = l.img.w;
        if (l.h <= 0) l.h = l.img.h;
        if (images == 0 && (proj == null || proj.optBoolean("auto", false))) {
          width = l.w;
          height = l.h;
        }
        if (!o.has("origin") && !o.has("parent")) {
          l.x = width * .5f;
          l.y = height * .5f;
        }
        String align = val(o, "alignment", "").toLowerCase(Locale.ROOT);
        float dx = align.contains("left") ? l.w / 2 : align.contains("right") ? -l.w / 2 : 0;
        float dy = align.contains("top") ? -l.h / 2 : align.contains("bottom") ? l.h / 2 : 0;
        l.x += l.a * dx + l.c * dy;
        l.y += l.b * dx + l.d * dy;
        if (fx != null)
          for (int j = 0; j < fx.length(); j++) {
            JSONObject f = fx.optJSONObject(j);
            if (f == null || !enabled(f)) continue;
            String z = f.optString("file", "").toLowerCase(Locale.ROOT);
            if (z.endsWith("/vhs/effect.json") && o.optInt("colorBlendMode") == 31)
              l.hologram = true;
            if (z.contains("wave") || z.contains("water") || z.contains("flow")) l.wave = 1;
            if (z.contains("shake") || z.contains("wind") || z.contains("pulse")) l.shake = 1;
            if (z.contains("light") || z.contains("glow") || z.contains("bloom")) l.glow = 1;
          }
        l.entry =
            new Entry(
                sourceId,
                i,
                o,
                l.hologram
                    ? R.string.layer_hologram
                    : l.puppet != null ? R.string.layer_puppet : R.string.layer_image);
        layers.add(l);
        images++;
      } catch (Exception ex) {
        missed++;
        if (reason == null && ex instanceof IOException) reason = ex.getMessage();
        Log.w("Duo", "Layer " + i + ": " + ex);
      }
    }
    if (layers.isEmpty())
      throw new IOException(reason != null ? reason : AppLanguage.message(R.string.no_layers));
    custom = width == 5120 && height == 2160;
    for (int i = 0; i < 10 && custom; i++) {
      String path =
          "materials/goku ultra instinct-" + auraNames[i].toLowerCase(Locale.ROOT) + ".tex";
      Img img = bitmaps.get(path);
      if (img == null) custom = false;
      else aura[i] = img.tex;
    }
    if (custom) {
      int id = Gl.newTex(GL_TEXTURE_2D, true);
      tex.add(id);
      aura[10] = id;
      byte[] bytes = new byte[65536];
      new Random(6809).nextBytes(bytes);
      ByteBuffer buf = ByteBuffer.allocateDirect(bytes.length);
      buf.put(bytes);
      buf.position(0);
      glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, 256, 256, 0, GL_RED, GL_UNSIGNED_BYTE, buf);
    }
    final int skipped = missed + other;
    final int imageCount = images;
    final int approxCount = approximated;
    final int effectCount = effects;
    final String version = p.version;
    report =
        () -> {
          String format = version.isEmpty() ? AppLanguage.message(R.string.folder) : version;
          return custom
              ? AppLanguage.message(
                  R.string.preset_status, format, AppLanguage.message(R.string.aura_status))
              : AppLanguage.message(
                  R.string.scene_summary, format, imageCount, approxCount, skipped);
        };
    Log.i(
        "Duo",
        report.text()
            + " effects="
            + effectCount
            + " textures="
            + bitmaps.size()
            + " remaining="
            + budget);
  }

  float viewX, viewY;

  final PanelLayout.Crop frame = new PanelLayout.Crop();

  void render(
      Config cfg,
      boolean lower,
      PanelLayout layout,
      boolean paired,
      int viewportW,
      int viewportH,
      float time,
      Hub hub)
      throws Exception {
    int i = layout.cropIndex(cfg.slot(lower), paired), n = layout.cropIndex(lower ? 4 : 3, paired);
    boolean moving = cfg.motion && !staticImage;
    float t = moving ? time : 0;
    glDisable(GL_BLEND);
    glClearColor(clear[0], clear[1], clear[2], 1);
    glClear(GL_COLOR_BUFFER_BIT);
    layout.frame(
        frame,
        lower,
        cfg.linked && paired,
        width,
        height,
        cfg.zoom[i] * .01f,
        cfg.x[i] / 1024f,
        cfg.y[i] / 1024f,
        cfg.zoom[n] * .01f,
        cfg.x[n] / 1024f,
        cfg.y[n] / 1024f);
    frame.cover(viewportW, viewportH);
    float vw = frame.width, vh = frame.height, cx = frame.x, cy = frame.y;
    viewX = vw / width;
    viewY = vh / height;
    if (idle || custom) {
      Gl g = hub.program(idle ? "idle" : "aura");
      g.begin();
      glUniform1f(g.u("T"), t);
      glUniform4f(g.u("crop"), cx - width * .5f, cy - height * .5f, vw, vh);
      if (custom) {
        for (int j = 0; j < aura.length; j++) {
          glActiveTexture(GL_TEXTURE0 + j);
          glBindTexture(GL_TEXTURE_2D, aura[j]);
          glUniform1i(g.u(uniforms[j]), j);
        }
      }
      Gl.draw();
      glActiveTexture(GL_TEXTURE0);
      return;
    }

    if (video != null) {
      if (!ready || !receivedFrame) return;
      Gl g = hub.program("movie");
      g.begin();
      glBindTexture(GL_TEXTURE_EXTERNAL_OES, external);
      if (lastTex != hub.tick) {
        frames.updateTexImage();
        frames.getTransformMatrix(transform);
        lastTex = hub.tick;
        latchedFrame = true;
      }
      glUniformMatrix4fv(g.u("transform"), 1, false, transform, 0);
      g.matrix(width / vw, 0, 0, height / vh, (width - 2 * cx) / vw, (height - 2 * cy) / vh);
      Gl.draw();
      return;
    }
    Gl current = null;
    glEnable(GL_BLEND);
    int layerIndex = 0;
    for (Layer l : layers) {
      float phase = t * 3 + layerIndex++ * .62f;
      if (l.entry != null && cfg.hidden.contains(l.entry.key)) continue;
      Gl g = hub.program(l.puppet != null ? "puppet" : l.sprite == null ? "layer" : "sprites");
      if (g != current) {
        g.begin();
        current = g;
      }
      glBlendFunc(GL_SRC_ALPHA, l.add || l.hologram ? GL_ONE : GL_ONE_MINUS_SRC_ALPHA);
      float sway = moving ? (float) Math.sin(t) * Math.min(.04f, l.depth * .012f) * width : 0;
      float drift = moving ? 1.014f + .012f * (float) Math.sin(t) : 1;
      float x = (l.x - width / 2) * drift + width / 2 + sway,
          y = (l.y - height / 2) * drift + height / 2;
      glUniform4f(g.u("tint"), l.r, l.g, l.blue, l.alpha);
      if (l.sprite != null) {
        boolean ring = l.sprite.kind == SceneEffects.RING;
        float sx = (ring ? l.w : 2f) * drift, sy = (ring ? l.h : 2f) * drift;
        g.matrix(
            l.a * sx / vw,
            l.b * sx / vh,
            l.c * sy / vw,
            l.d * sy / vh,
            2 * (x - cx) / vw,
            2 * (y - cy) / vh);
        glUniform2f(g.u("extent"), l.w, l.h);
        l.sprite.draw(g, moving ? (hub.frameMs % 86400000L) * .001f : 0);
        continue;
      }
      g.matrix(
          l.a * l.w * drift / vw,
          l.b * l.w * drift / vh,
          l.c * l.h * drift / vw,
          l.d * l.h * drift / vh,
          2 * (x - cx) / vw,
          2 * (y - cy) / vh);
      glBindTexture(GL_TEXTURE_2D, l.img.tex);
      boolean atlas = l.img.sheet != null;
      float[] uvMat = atlas ? l.img.sheet.frame(moving ? hub.frameMs : 0) : UNIT;
      glUniformMatrix3fv(g.u("frameUv"), 1, false, uvMat, 0);
      glUniform2f(g.u("uvLimit"), atlas ? 1f : l.img.uMax, atlas ? 1f : l.img.vMax);
      glUniform1f(g.u("hologram"), l.hologram ? 1f : 0f);
      if (moving && l.puppet != null) glUniform4f(g.u("effect"), t * 3, 0, 0, l.glow);
      else if (moving) glUniform4f(g.u("effect"), phase, l.wave, l.shake, l.glow);
      else glUniform4f(g.u("effect"), 0, 0, 0, 0);
      if (l.puppet != null) l.puppet.draw(g, moving ? hub.frameMs : 0, l.w, l.h);
      else Gl.draw();
    }
    glDisable(GL_BLEND);
  }
}
