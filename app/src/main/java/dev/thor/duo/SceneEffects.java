package dev.thor.duo;

import static android.opengl.GLES30.*;
import static dev.thor.duo.Scene.*;

import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A bounded subset of sprite emitters and circular composition effects. Reads declarative settings
 * only. No third-party shaders or scripts are run.
 */
final class SceneEffects {
  static final int STAR = 1, PETAL = 2, EMBER = 3, MIST = 4, RING = 5;
  final int kind;
  int count = 1;
  float life = 5, size = 10, seed, vx, vy, originX, originY, radius;

  SceneEffects(int kind) {
    this.kind = kind;
  }

  static float clamp(float v, float lo, float hi) {
    return Math.max(lo, Math.min(hi, v));
  }

  static JSONObject first(JSONObject obj, String key) {
    JSONArray list = obj.optJSONArray(key);
    return list == null ? null : list.optJSONObject(0);
  }

  static float number(JSONObject obj, String key, float fallback) {
    return vec(obj, key, fallback)[0];
  }

  static float mean(JSONObject obj, float fallback) {
    float lo = number(obj, "min", fallback);
    return (lo + number(obj, "max", lo)) * .5f;
  }

  static void tint(Layer l, float[] c) {
    l.r *= c[0];
    l.g *= c[1];
    l.blue *= c[2];
  }

  static SceneEffects particle(Pack p, JSONObject obj, Layer l, int capacity) throws Exception {
    String file = val(obj, "particle", "");
    if (capacity <= 0 || !p.has(file)) return null;
    JSONObject src = Library.json(p, file);
    JSONObject render = first(src, "renderer"), emit = first(src, "emitter");
    if (render == null || emit == null || !render.optString("name").startsWith("sprite"))
      return null;
    String material = val(src, "material", "");
    String texture = "";
    if (p.has(material)) {
      JSONObject pass = first(Library.json(p, material), "passes");
      JSONArray tex = pass == null ? null : pass.optJSONArray("textures");
      if (tex != null) texture = tex.optString(0);
    }
    String type = (texture + " " + file).toLowerCase(Locale.ROOT);
    int kind;
    if (type.contains("petal") || type.contains("leaves") || type.contains("sakura")) kind = PETAL;
    else if (type.contains("ember")) kind = EMBER;
    else if (type.contains("fog") || type.contains("mist")) kind = MIST;
    else if (type.contains("star") || type.contains("halo")) kind = STAR;
    else return null;
    SceneEffects e = new SceneEffects(kind);
    JSONObject ov = obj.optJSONObject("instanceoverride");
    float[] ext = vec(emit, "distancemax", 512, 256);
    if ("sphererandom".equals(emit.optString("name"))) {
      float[] dirs = vec(emit, "directions", 1, 1);
      ext[1] = ext[0] * dirs[1];
      ext[0] *= dirs[0];
    }
    float[] center = vec(emit, "origin", 0, 0);
    e.originX = center[0];
    e.originY = center[1];
    l.w = clamp(Math.abs(ext[0]), 1, 16384);
    l.h = clamp(Math.abs(ext[1]), 1, 16384);
    e.seed = obj.optInt("id", file.hashCode()) & 65535;
    float alpha = 1;
    float[] color = {1, 1, 1};
    JSONArray init = src.optJSONArray("initializer");
    if (init != null)
      for (int i = 0; i < Math.min(64, init.length()); i++) {
        JSONObject z = init.optJSONObject(i);
        if (z == null) continue;
        switch (z.optString("name")) {
          case "lifetimerandom":
            e.life = mean(z, 5);
            break;
          case "sizerandom":
            e.size = mean(z, 10);
            break;
          case "alpharandom":
            alpha = mean(z, 1);
            break;
          case "velocityrandom":
            float[] v = vec(z, "min", 0, 0), w = vec(z, "max", v[0], v[1]);
            e.vx = (v[0] + w[0]) * .5f;
            e.vy = (v[1] + w[1]) * .5f;
            break;
          case "colorrandom":
            float[] c = vec(z, "min", 255, 255, 255);
            for (int j = 0; j < 3; j++) color[j] = c[j] / 255;
            break;
        }
      }
    if (kind == EMBER && e.vy == 0) e.vy = 155;
    if (kind == PETAL) e.vy = Math.min(e.vy, -145);
    e.life = clamp(e.life * number(ov, "lifetime", 1), .35f, 60);
    float scale = clamp(number(ov, "size", 1), 0, 10);
    e.size =
        clamp(
            e.size * scale, 1, kind == MIST ? 1900 : kind == PETAL ? 80 : kind == EMBER ? 38 : 40);
    float speed = clamp(number(ov, "speed", 1), 0, 6);
    e.vx *= speed;
    e.vy *= speed;
    float rate = number(emit, "rate", 10) * number(ov, "rate", 1);
    float population =
        Math.min(number(src, "maxcount", 256), e.life * rate) * number(ov, "count", 1);
    if (!(population > 0) || scale == 0) return null;
    e.count = Math.min(capacity, Math.round(clamp(population, 1, kind == MIST ? 6 : 256)));
    tint(l, vec(ov, "colorn", color));
    l.alpha *= clamp(alpha * number(ov, "alpha", 1), 0, 1);
    l.add = kind != PETAL;
    return e;
  }

  // Approximate spectrum rings with the authored radius and colour.
  // This effect deliberately uses the shared animation clock only.
  static SceneEffects ring(JSONArray fx, Layer l) {
    if (fx == null) return null;
    for (int i = 0; i < fx.length(); i++) {
      JSONObject f = fx.optJSONObject(i);
      if (f == null || !enabled(f)) continue;
      JSONObject pass = first(f, "passes");
      JSONObject c = pass == null ? null : pass.optJSONObject("constantshadervalues");
      if (c == null || !c.has("Radius") || !c.has("Max Freq Range") || !c.has("Color")) continue;
      SceneEffects e = new SceneEffects(RING);
      e.radius = clamp(number(c, "Radius", .25f), .01f, .49f);
      tint(l, vec(c, "Color", 1, .6f, .1f));
      l.alpha *= clamp(number(c, "Brightness", .06f) * 15, 0, 1);
      l.add = true;
      return e;
    }
    return null;
  }

  void draw(Gl g, float seconds) {
    glUniform4f(g.u("style"), kind, seconds, life, seed);
    glUniform4f(g.u("motion"), vx, vy, size, radius);
    glUniform2f(g.u("center"), originX, originY);
    glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, count);
  }
}
