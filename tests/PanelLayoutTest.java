package dev.thor.duo;

public final class PanelLayoutTest {
  static void near(float actual, float expected) {
    if (Math.abs(actual - expected) > .02f || !Float.isFinite(actual))
      throw new AssertionError(actual + " expected " + expected);
  }

  static PanelLayout.Crop crop(PanelLayout pair, boolean second, boolean linked) {
    PanelLayout.Crop c = new PanelLayout.Crop();
    pair.frame(c, second, linked, 4096, 1728, 1, 0, 0, 1, 0, 0);
    return c;
  }

  static void checkPanBounds(PanelLayout layout) {
    PanelLayout.Crop frame = new PanelLayout.Crop();
    PanelLayout.PanLimits limits = new PanelLayout.PanLimits();
    layout.frame(frame, false, false, 1920, 1080, 1, 0, 0, 1, 0, 0, limits, false);
    near(limits.x.clamp(800), 0);
    near(limits.y.clamp(-650), 0);
    limits = new PanelLayout.PanLimits();
    layout.frame(frame, false, false, 3840, 1080, 1, 0, 0, 1, 0, 0, limits, false);
    near(limits.x.clamp(900), 512);
    near(limits.y.clamp(-700), 0);
    limits = new PanelLayout.PanLimits();
    layout.frame(frame, false, false, 1920, 1080, 2, 0, 0, 1, 0, 0, limits, false);
    near(limits.y.clamp(-900), -512);
    near(limits.x.clamp(900), 512);
    near(limits.x.clamp(512 - 3), 509);
    for (boolean fine : new boolean[] {false, true}) {
      for (boolean bottom : new boolean[] {false, true}) {
        limits = new PanelLayout.PanLimits();
        layout.frame(frame, bottom, true, 4096, 1728, 1, .15f, 0, 1, 0, 0, limits, fine);
        if (!fine) near(limits.y.clamp(400), 0);
        if (fine) {
          if (bottom) near(limits.y.clamp(-400), 0);
          else near(limits.y.clamp(400), 0);
        }
      }
    }
  }

  static void checkRotation(PanelLayout initial) {
    checkPanBounds(initial);
    java.util.Set<Integer> linked = new java.util.HashSet<>();
    for (int top = 1; top <= 2; top++)
      for (int bottom = 1; bottom <= 2; bottom++) {
        PanelLayout layout = initial.oriented(top, bottom);
        if (!linked.add(layout.cropIndex(0, true)))
          throw new AssertionError("Shared orientation collision");
        for (boolean other : new boolean[] {false, true}) {
          PanelLayout.Panel panel = layout.panel(other);
          boolean portrait = (other ? bottom : top) == PanelLayout.PORTRAIT;
          if (panel.portrait() != portrait) throw new AssertionError("Mixed orientation");
          int w = other ? 1240 : 1920;
          near(panel.width, portrait ? 1080 : w);
          near(panel.height, portrait ? w : 1080);
          near(panel.inches, other ? 3.92f : 6f);
          for (int role : new int[] {other ? 2 : 1, other ? 4 : 3}) {
            int id = layout.cropIndex(role, true);
            if (PanelLayout.role(id) != role || PanelLayout.fine(id) != (role >= 3))
              throw new AssertionError("Bad crop role");
            if (layout.forSurface(!other, 1080, 1920).cropIndex(role, true) != id
                || layout.forSurface(!other, 1920, 1080).cropIndex(role, true) != id)
              throw new AssertionError("Other panel changed crop");
            if (layout.forSurface(other, panel.height, panel.width).cropIndex(role, true) == id)
              throw new AssertionError("A rotated panel kept the wrong crop");
          }
          PanelLayout.Crop r = crop(layout, other, true);
          float x = r.x, y = r.y, ow = r.width, oh = r.height;
          r.cover(panel.height, panel.width);
          near(x, r.x);
          near(y, r.y);
          near(r.width / r.height, (float) panel.height / panel.width);
          if (r.width > ow + .001 || r.height > oh + .001)
            throw new AssertionError("Out of bounds");
        }
      }
    for (int t = 1; t <= 2; t++) {
      PanelLayout p = initial.oriented(t, 0);
      if (!linked.add(p.cropIndex(0, false))) throw new AssertionError("Phone crop was reused");
      PanelLayout.Panel m = p.main.override(new int[] {2160, 1440, 0}, 0);
      near(m.width, t == 1 ? 2160 : 1440);
      near(m.height, t == 1 ? 1440 : 2160);
    }
    System.out.println("4 dual and 2 single orientation profiles passed");
  }

  public static void main(String[] args) {
    PanelLayout.Panel primary = new PanelLayout.Panel(1920, 1080, 6);
    PanelLayout.Panel secondary = new PanelLayout.Panel(1240, 1080, 3.92f);
    PanelLayout legacy = new PanelLayout(primary, secondary, false, false, 20.2f);
    near(secondary.mmH / primary.mmH, .875241f);
    near(legacy.gap / primary.mmH * 1080, 292f);
    PanelLayout.Panel custom = primary.override(new int[] {0, 1440, 800, 0, 0, 0}, 0);
    near(custom.inches, 8);
    near(custom.width, 1920);
    near(custom.height, 1440);
    for (boolean preview : new boolean[] {false, true}) {
      if (PanelLayout.paired(PanelLayout.AUTO, false, preview)
          || !PanelLayout.paired(PanelLayout.AUTO, true, preview)
          || PanelLayout.paired(PanelLayout.SINGLE, true, preview)
          || PanelLayout.paired(PanelLayout.DUAL, false, preview) != preview)
        throw new AssertionError("Display selection did not match the available panels");
    }
    PanelLayout phone =
        new PanelLayout(new PanelLayout.Panel(1080, 2280, 6.2f), secondary, true, true, 20);
    PanelLayout.Crop single = crop(phone, false, false);
    near(single.x, 2048);
    near(single.y, 864);
    near(single.width / single.height, 1080f / 2280f);
    int combinations = 0;
    checkRotation(legacy);
    for (PanelLayout.Panel p :
        new PanelLayout.Panel[] {primary, custom, new PanelLayout.Panel(1080, 2220, 6.7f)})
      for (PanelLayout.Panel q :
          new PanelLayout.Panel[] {secondary, primary, new PanelLayout.Panel(1700, 2600, 11.3f)})
        for (boolean across : new boolean[] {false, true})
          for (boolean swap : new boolean[] {false, true})
            for (float gap : new float[] {0, 5.5f, 20.2f, 86}) {
              PanelLayout pair = new PanelLayout(p, q, across, swap, gap);
              PanelLayout.Crop a = crop(pair, false, true), b = crop(pair, true, true);
              near(a.width / a.height, p.width / (float) p.height);
              near(b.width / b.height, q.width / (float) q.height);
              near(a.width / p.mmW, b.height / q.mmH);
              float gapPx = gap * a.width / p.mmW;
              if (across) {
                near(a.y, b.y);
                near((b.x - a.x) * (swap ? -1 : 1), .5f * (a.width + b.width) + gapPx);
              } else {
                near(a.x, b.x);
                near((a.y - b.y) * (swap ? -1 : 1), .5f * (a.height + b.height) + gapPx);
              }
              PanelLayout.Crop separate = crop(pair, true, false);
              near(separate.x, 2048);
              near(separate.y, 864);
              near(separate.width / separate.height, q.width / (float) q.height);
              for (boolean second : new boolean[] {false, true}) {
                PanelLayout.Crop c = new PanelLayout.Crop();
                pair.frame(c, second, true, 900, 1600, 1.2f, 1, -1, .5f, -1, 1);
                if (c.x < c.width / 2 - .01
                    || c.x + c.width / 2 > 900.01
                    || c.y < c.height / 2 - .01
                    || c.y + c.height / 2 > 1600.01)
                  throw new AssertionError("Crop exceeds scene bounds");
              }
              combinations++;
            }
    System.out.println(combinations + " panel layouts passed");
  }
}
