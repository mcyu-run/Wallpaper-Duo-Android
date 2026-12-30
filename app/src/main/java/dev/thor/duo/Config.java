package dev.thor.duo;

import static dev.thor.duo.Library.*;

import android.content.SharedPreferences;
import android.os.Bundle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Slots 0–2 hold the linked source and separate top/bottom sources. Slots 3 and 4 are per-screen
 * crop offsets relative to slot 0.
 */
final class Config {
  boolean linked = true, motion = true;
  long revision;
  int fps = 30, idleSeconds = 60;
  String[] still = {"", "", ""};
  boolean[] lite = new boolean[3];

  String key(int slot) {
    if (!still[slot].isEmpty()) return still[slot];
    return (lite[slot] ? "copy:" : "") + id[slot];
  }

  void preset(int rate) {
    fps = rate;
    idleSeconds = Playback.timeoutFor(rate);
  }

  // Overrides: long edge, short edge, diagonal in hundredths of an inch.
  // Zero reads the current measurement. Gap is tenths of a mm, -1 is auto.
  int[] screen = new int[6];
  int gap = -1;
  boolean horizontal, reverse;
  String secondaryName = "";
  int panelMode = PanelLayout.AUTO;

  void copyScreens(Config other) {
    screen = other.screen.clone();
    gap = other.gap;
    horizontal = other.horizontal;
    reverse = other.reverse;
    secondaryName = other.secondaryName;
    panelMode = other.panelMode;
  }

  String[] id = {hasMaster ? "master" : "demo", "demo", "demo"};
  int[] zoom = new int[PanelLayout.CROP_COUNT],
      x = new int[PanelLayout.CROP_COUNT],
      y = new int[PanelLayout.CROP_COUNT];
  // Editor-only simulation. Never written to wallpaper preferences.
  int[] previewOrientation = new int[2];

  Config() {
    java.util.Arrays.fill(zoom, 100);
    if (hasMaster) {
      zoom[0] = 119;
      x[0] = -49;
      y[0] = -142;
    }
    inheritLegacyCrops();
  }

  private void inheritLegacyCrops() {
    for (int i = 5; i < zoom.length; i++) {
      int old = PanelLayout.role(i);
      zoom[i] = zoom[old];
      x[i] = x[old];
      y[i] = y[old];
    }
  }

  private void migrateEdges() {
    for (int i = 0; i < 6; i += 3) {
      int w = screen[i], h = screen[i + 1];
      if (w == 0 && h == 0) continue;
      PanelLayout.Panel p =
          i == 0 ? Screens.current.primary.panel : Screens.current.secondPanel(secondaryName);
      if (w > 0 && h > 0 ? w < h : p.portrait()) {
        screen[i] = h;
        screen[i + 1] = w;
      }
    }
  }

  // Imported sources are immutable. The source ID and object index identify
  // the same layer after a restart, even when two layers share a texture.
  final Set<String> hidden = new HashSet<>();

  int slot(boolean lower) {
    return linked ? 0 : lower ? 2 : 1;
  }

  Config copy() {
    Config v = new Config();
    v.hidden.addAll(hidden);
    v.revision = revision;
    v.linked = linked;
    v.motion = motion;
    v.fps = fps;
    v.idleSeconds = idleSeconds;
    v.still = still.clone();
    v.lite = lite.clone();
    v.copyScreens(this);
    v.id = id.clone();
    v.previewOrientation = previewOrientation.clone();
    v.zoom = zoom.clone();
    v.x = x.clone();
    v.y = y.clone();
    return v;
  }

  static Config read() {
    Config v = new Config();
    if (!prefs.contains("layout2")) return v;
    v.revision = prefs.getLong("revision", 0);
    v.hidden.addAll(prefs.getStringSet("hiddenLayers", Collections.emptySet()));
    v.linked = prefs.getBoolean("link", true);
    v.motion = prefs.getBoolean("motion", true);
    v.fps = prefs.getInt("fps", 30);
    v.idleSeconds = prefs.getInt("idleSeconds", Playback.timeoutFor(v.fps));
    v.gap = prefs.getInt("gapMm10", -1);
    if (!prefs.contains("gapMm10") && prefs.contains("gap")) {
      v.gap = Math.round(prefs.getInt("gap", 292) * 10 / 14.4548f);
    }
    v.horizontal = prefs.getBoolean("horizontal", false);
    v.reverse = prefs.getBoolean("reverse", false);
    v.secondaryName = prefs.getString("displayName", "");
    v.panelMode = prefs.getInt("panelMode", PanelLayout.AUTO);
    for (int i = 0; i < 6; i++) v.screen[i] = prefs.getInt("displayOverride" + i, 0);
    boolean legacy = !prefs.contains("orientationCrops");
    if (legacy) v.migrateEdges();
    for (int i = 0; i < (legacy ? 5 : v.zoom.length); i++) {
      if (i < 3) {
        v.id[i] = prefs.getString("i" + i, v.id[i]);
        String old = prefs.getString("still" + i, "");
        if (old.startsWith("frame-") && new java.io.File(Library.dir(old), "image.png").isFile())
          v.still[i] = old;
        v.lite[i] = prefs.getBoolean("lite" + i, false) && VideoCopy.file(v.id[i]).isFile();
      }
      v.zoom[i] = prefs.getInt("z" + i, v.zoom[i]);
      v.x[i] = prefs.getInt("x" + i, v.x[i]);
      v.y[i] = prefs.getInt("y" + i, v.y[i]);
    }
    if (legacy) v.inheritLegacyCrops();
    return v;
  }

  void save() {
    revision = System.currentTimeMillis();
    SharedPreferences.Editor e =
        prefs
            .edit()
            .putLong("revision", revision)
            .putBoolean("layout2", true)
            .putBoolean("orientationCrops", true)
            .putStringSet("hiddenLayers", new HashSet<>(hidden))
            .putBoolean("link", linked)
            .putBoolean("motion", motion)
            .putInt("gapMm10", gap)
            .putBoolean("horizontal", horizontal)
            .putBoolean("reverse", reverse)
            .putString("displayName", secondaryName)
            .putInt("panelMode", panelMode)
            .putInt("idleSeconds", idleSeconds)
            .putInt("fps", fps);
    for (int i = 0; i < 6; i++) e.putInt("displayOverride" + i, screen[i]);
    for (int i = 0; i < 3; i++)
      e.putString("i" + i, id[i]).putString("still" + i, still[i]).putBoolean("lite" + i, lite[i]);
    for (int i = 0; i < zoom.length; i++)
      e.putInt("z" + i, zoom[i]).putInt("x" + i, x[i]).putInt("y" + i, y[i]);
    e.apply();
  }

  // Store the editing draft separately from the running wallpaper.
  void putDraft(Bundle state) {
    state.putStringArrayList("hiddenLayers", new ArrayList<>(hidden));
    state.putBoolean("linked", linked);
    state.putBoolean("motion", motion);
    state.putInt("fps", fps);
    state.putInt("idleSeconds", idleSeconds);
    state.putStringArray("still", still.clone());
    state.putBooleanArray("lite", lite.clone());
    state.putInt("gap", gap);
    state.putBoolean("horizontal", horizontal);
    state.putBoolean("reverse", reverse);
    state.putString("displayName", secondaryName);
    state.putInt("panelMode", panelMode);
    state.putIntArray("displayOverride", screen.clone());
    state.putStringArray("sources", id.clone());
    state.putIntArray("previewOrientation", previewOrientation.clone());
    state.putIntArray("zoom", zoom.clone());
    state.putIntArray("panX", x.clone());
    state.putIntArray("panY", y.clone());
  }

  static Config restore(Bundle state) {
    if (state == null || !state.containsKey("sources")) return read();
    Config draft = new Config();
    ArrayList<String> hidden = state.getStringArrayList("hiddenLayers");
    if (hidden != null) draft.hidden.addAll(hidden);
    draft.linked = state.getBoolean("linked");
    draft.motion = state.getBoolean("motion");
    draft.fps = state.getInt("fps");
    draft.idleSeconds = state.getInt("idleSeconds", Playback.timeoutFor(draft.fps));
    if (state.containsKey("still")) draft.still = state.getStringArray("still");
    if (state.containsKey("lite")) draft.lite = state.getBooleanArray("lite");
    draft.gap = state.getInt("gap", -1);
    draft.horizontal = state.getBoolean("horizontal");
    draft.reverse = state.getBoolean("reverse");
    draft.secondaryName = state.getString("displayName", "");
    draft.panelMode = state.getInt("panelMode", PanelLayout.AUTO);
    if (state.containsKey("displayOverride")) draft.screen = state.getIntArray("displayOverride");
    draft.id = state.getStringArray("sources");
    if (state.containsKey("previewOrientation"))
      draft.previewOrientation = state.getIntArray("previewOrientation");
    int count = Math.min(draft.zoom.length, state.getIntArray("zoom").length);
    System.arraycopy(state.getIntArray("zoom"), 0, draft.zoom, 0, count);
    System.arraycopy(state.getIntArray("panX"), 0, draft.x, 0, count);
    System.arraycopy(state.getIntArray("panY"), 0, draft.y, 0, count);
    if (count == 5) {
      draft.migrateEdges();
      draft.inheritLegacyCrops();
    }
    return draft;
  }

  // Replacing a source resets its orientations together. The editor's Reset
  // button only touches the crop currently on screen.
  void resetSource(int source) {
    still[source] = "";
    lite[source] = false;
    for (int i = 0; i < zoom.length; i++)
      if (PanelLayout.role(i) == source || (source == 0 && PanelLayout.fine(i))) resetCrop(i);
  }

  void resetCrop(int slot) {
    x[slot] = y[slot] = 0;
    zoom[slot] = 100;
    if (PanelLayout.role(slot) != 0) return;
    // Importing a new wallpaper must not overwrite device calibration.
    if (id[0].equals("master") || (id[0].equals("demo") && hasDemo)) {
      zoom[slot] = 119;
      x[slot] = -49;
      y[slot] = -142;
    }
  }
}
