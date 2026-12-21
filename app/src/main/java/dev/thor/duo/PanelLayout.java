package dev.thor.duo;

/**
 * Display measurements share one coordinate system, in millimetres. The scene uses positive Y
 * upwards. The editor uses positive Y downwards.
 */
final class PanelLayout {
  static final int AUTO = 0, SINGLE = 1, DUAL = 2;

  static boolean paired(int mode, boolean connected, boolean preview) {
    return mode != SINGLE && (connected || (preview && mode == DUAL));
  }

  // Legacy indices 0-4 store landscape. Each individual crop follows its own
  // panel, while the shared crop follows both panels' orientations.
  static final int CROP_COUNT = 14;
  static final int FOLLOW = 0, LANDSCAPE = 1, PORTRAIT = 2;

  int cropIndex(int role, boolean paired) {
    if (role == 0) {
      if (!paired) return main.portrait() ? 13 : 12;
      if (secondary.portrait()) return main.portrait() ? 11 : 10;
      return main.portrait() ? 5 : 0;
    }
    return role + (panel(role == 2 || role == 4).portrait() ? 5 : 0);
  }

  static int role(int index) {
    return index >= 10 ? 0 : index % 5;
  }

  static boolean fine(int index) {
    return role(index) >= 3;
  }

  static final class Panel {
    final int width, height;
    final float inches, mmW, mmH;

    Panel(int width, int height, float inches) {
      this.width = width;
      this.height = height;
      this.inches = inches;
      float mmPerPixel = (float) (25.4 * inches / Math.hypot(width, height));
      mmW = width * mmPerPixel;
      mmH = height * mmPerPixel;
    }

    boolean portrait() {
      return height > width;
    }

    Panel oriented(int direction) {
      if (direction == FOLLOW || (direction == PORTRAIT) == portrait() || width == height)
        return this;
      return new Panel(height, width, inches);
    }

    Panel override(int[] user, int index) {
      int w = user[index], h = user[index + 1], size = user[index + 2];
      if (w == 0 && h == 0 && size == 0) return this;
      // Calibration follows the long and short edges through a quarter turn.
      int longest = w == 0 ? Math.max(width, height) : w;
      int shortest = h == 0 ? Math.min(width, height) : h;
      int a = Math.max(longest, shortest), b = Math.min(longest, shortest);
      return new Panel(portrait() ? b : a, portrait() ? a : b, size == 0 ? inches : size / 100f);
    }
  }

  static final class Crop {
    float width, height, x, y;

    // A surface resize may precede the display event. Preserve the aspect ratio.
    void cover(int viewportW, int viewportH) {
      if (viewportW <= 0 || viewportH <= 0) return;
      float ratio = (float) viewportW / viewportH;
      if (width > height * ratio) width = height * ratio;
      else height = width / ratio;
    }
  }

  final Panel main, secondary;
  final boolean horizontal, reverse;
  final float gap, width, height;

  PanelLayout(Panel main, Panel secondary, boolean horizontal, boolean reverse, float gap) {
    this.main = main;
    this.secondary = secondary;
    this.horizontal = horizontal;
    this.reverse = reverse;
    this.gap = gap;
    width = horizontal ? main.mmW + gap + secondary.mmW : Math.max(main.mmW, secondary.mmW);
    height = horizontal ? Math.max(main.mmH, secondary.mmH) : main.mmH + gap + secondary.mmH;
  }

  PanelLayout oriented(int primary, int other) {
    Panel a = main.oriented(primary), b = secondary.oriented(other);
    return a == main && b == secondary ? this : new PanelLayout(a, b, horizontal, reverse, gap);
  }

  PanelLayout forSurface(boolean second, int w, int h) {
    if (w == h) return this;
    int orientation = w > h ? LANDSCAPE : PORTRAIT;
    return second ? oriented(FOLLOW, orientation) : oriented(orientation, FOLLOW);
  }

  Panel panel(boolean second) {
    return second ? secondary : main;
  }

  float offset(boolean second) {
    Panel other = panel(!second);
    return ((second ^ reverse) ? 1 : -1) * .5f * ((horizontal ? other.mmW : other.mmH) + gap);
  }

  static float bound(float v, float span, float total) {
    return span >= total ? total * .5f : Math.max(span * .5f, Math.min(total - span * .5f, v));
  }

  // A pan unit moves the crop center by 1/2048 of the source dimension.
  static final class PanAxis {
    int min, max;
    boolean movable;

    void include(float lo, float hi) {
      lo = Math.max(-1024, lo);
      hi = Math.min(1024, hi);
      if (hi - lo < .001f) return;
      // Round outwards so the last integer setting can reach the exact edge.
      int left = (int) Math.floor(lo + .0005f), right = (int) Math.ceil(hi - .0005f);
      min = movable ? Math.min(min, left) : left;
      max = movable ? Math.max(max, right) : right;
      movable = true;
    }

    float clamp(float value) {
      return Math.max(min, Math.min(max, value));
    }

    void measure(
        float source,
        float whole,
        float panel,
        float origin,
        float shift,
        float local,
        boolean fine) {
      float extent = Math.max(0, 1024 * (1 - panel / source));
      if (extent < .001f) return;
      if (fine) {
        float center = ((origin + shift) / source - .5f) * 2048;
        include(-extent - center, extent - center);
      } else {
        float travel = Math.max(0, 1024 * (1 - whole / source));
        float center = shift / source * 2048 + local * 1024;
        include(Math.max(-travel, -extent - center), Math.min(travel, extent - center));
      }
    }
  }

  static final class PanLimits {
    final PanAxis x = new PanAxis(), y = new PanAxis();
  }

  void frame(
      Crop out,
      boolean second,
      boolean linked,
      float sourceW,
      float sourceH,
      float zoom,
      float panX,
      float panY,
      float localZoom,
      float localX,
      float localY) {
    frame(
        out, second, linked, sourceW, sourceH, zoom, panX, panY, localZoom, localX, localY, null,
        false);
  }

  void frame(
      Crop out,
      boolean second,
      boolean linked,
      float sourceW,
      float sourceH,
      float zoom,
      float panX,
      float panY,
      float localZoom,
      float localX,
      float localY,
      PanLimits limits,
      boolean localControl) {
    Panel p = panel(second);
    float boxW = linked ? width : p.mmW, boxH = linked ? height : p.mmH;
    float scale = Math.min(sourceW / boxW, sourceH / boxH) / zoom;
    float originX = bound(sourceW * (.5f + panX * .5f), boxW * scale, sourceW);
    float originY = bound(sourceH * (.5f + panY * .5f), boxH * scale, sourceH);
    float delta = linked ? offset(second) * scale : 0;
    float w = p.mmW * scale, h = p.mmH * scale;
    float fine = linked ? Math.max(Math.max(w / sourceW, h / sourceH), localZoom) : 1;
    out.width = w / fine;
    out.height = h / fine;
    if (limits != null) {
      limits.x.measure(
          sourceW,
          boxW * scale,
          out.width,
          originX,
          horizontal ? delta : 0,
          linked ? localX : 0,
          localControl);
      limits.y.measure(
          sourceH,
          boxH * scale,
          out.height,
          originY,
          horizontal ? 0 : -delta,
          linked ? localY : 0,
          localControl);
    }
    out.x =
        bound(
            originX + (horizontal ? delta : 0) + (linked ? localX * sourceW * .5f : 0),
            out.width,
            sourceW);
    out.y =
        bound(
            originY - (horizontal ? 0 : delta) + (linked ? localY * sourceH * .5f : 0),
            out.height,
            sourceH);
  }
}
