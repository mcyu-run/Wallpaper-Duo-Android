package dev.thor.duo;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import java.util.ArrayList;
import java.util.List;

/**
 * Read the current logical orientation, not the native panel mount orientation. Publish immutable
 * snapshots so that the render thread never polls Android.
 */
final class Screens {
  static final class Device {
    final String name;
    final int id;
    final PanelLayout.Panel panel;

    Device(Display display, String key, boolean main) {
      name = key;
      id = display.getDisplayId();
      DisplayMetrics metrics = new DisplayMetrics();
      display.getRealMetrics(metrics);
      int w = Math.max(1, metrics.widthPixels), h = Math.max(1, metrics.heightPixels);
      float dpi = (metrics.xdpi + metrics.ydpi) * .5f;
      if (!(dpi >= 45 && dpi <= 1500)) dpi = metrics.densityDpi > 0 ? metrics.densityDpi : 160;
      float diagonal = (float) Math.hypot(w, h) / dpi;
      // Both built-in panels of the AYN Thor report the same inaccurate DPI.
      if (knownPair() && Math.min(w, h) == 1080 && Math.max(w, h) == (main ? 1920 : 1240))
        diagonal = main ? 6f : 3.92f;
      panel = new PanelLayout.Panel(w, h, diagonal);
    }
  }

  static boolean knownPair() {
    return "AYN Thor".equalsIgnoreCase(Build.MODEL);
  }

  static final class Snapshot {
    final Device primary;
    final List<Device> others = new ArrayList<>();

    Snapshot(DisplayManager dm) {
      primary = new Device(dm.getDisplay(Display.DEFAULT_DISPLAY), "", true);
      // Prefer Android's presentation order, then include other public logical
      // panels (some dual-screen firmware doesn't mark the internal secondary).
      add(dm.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION));
      add(dm.getDisplays());
    }

    private void add(Display[] list) {
      for (Display d : list) {
        if (d.getDisplayId() == Display.DEFAULT_DISPLAY
            || !d.isValid()
            || (d.getFlags() & Display.FLAG_PRIVATE) != 0) continue;
        boolean duplicate = false;
        String name = d.getName();
        int number = 1;
        for (Device old : others) {
          if (old.id == d.getDisplayId()) duplicate = true;
          if (old.name.equals(name)) name = d.getName() + " (" + (++number) + ")";
        }
        if (!duplicate) others.add(new Device(d, name, false));
      }
    }

    private static boolean same(Device a, Device b) {
      return a.id == b.id
          && a.name.equals(b.name)
          && a.panel.width == b.panel.width
          && a.panel.height == b.panel.height
          && a.panel.inches == b.panel.inches;
    }

    boolean sameLayout(Snapshot other) {
      if (!same(primary, other.primary) || others.size() != other.others.size()) return false;
      for (int i = 0; i < others.size(); i++)
        if (!same(others.get(i), other.others.get(i))) return false;
      return true;
    }

    Device find(String name) {
      for (Device d : others) if (name.isEmpty() || name.equals(d.name)) return d;
      return null;
    }

    boolean dual(Config config, boolean preview) {
      return PanelLayout.paired(config.panelMode, find(config.secondaryName) != null, preview);
    }

    PanelLayout.Panel secondPanel(String name) {
      Device second = find(name);
      return second != null ? second.panel : primary.panel;
    }

    int automaticGap(String name) {
      Device device = find(name);
      return knownPair() && device != null && device.panel.inches == 3.92f ? 202 : 0;
    }

    PanelLayout preview(Config cfg) {
      return resolve(cfg).oriented(cfg.previewOrientation[0], cfg.previewOrientation[1]);
    }

    PanelLayout resolve(Config cfg) {
      return new PanelLayout(
          primary.panel.override(cfg.screen, 0),
          secondPanel(cfg.secondaryName).override(cfg.screen, 3),
          cfg.horizontal,
          cfg.reverse,
          (cfg.gap < 0 ? automaticGap(cfg.secondaryName) : cfg.gap) * .1f);
    }
  }

  static volatile Snapshot current;
  static Runnable update;

  static void refresh() {
    Snapshot next = new Snapshot(Library.app.getSystemService(DisplayManager.class));
    if (current.sameLayout(next)) return;
    current = next;
    if (update != null) update.run();
    Hub.instance.h.post(Hub.instance::wake);
  }

  static void init(Context app) {
    DisplayManager dm = app.getSystemService(DisplayManager.class);
    current = new Snapshot(dm);
    dm.registerDisplayListener(
        new DisplayManager.DisplayListener() {
          public void onDisplayAdded(int id) {
            refresh();
          }

          public void onDisplayRemoved(int id) {
            refresh();
          }

          public void onDisplayChanged(int id) {
            refresh();
          }
        },
        new Handler(Looper.getMainLooper()));
  }
}
