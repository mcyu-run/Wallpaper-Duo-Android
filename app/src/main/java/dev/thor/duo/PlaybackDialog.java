package dev.thor.duo;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import java.io.*;

final class PlaybackDialog {
  final MainActivity a;
  final int slot;
  final String id;
  final Config settings;
  final Handler main = new Handler(Looper.getMainLooper());
  final TextView[] modes = new TextView[3];
  final LinearLayout body;
  TextView original, copy, generate, description, delete;
  Spinner timeout;
  Dialog dialog;
  VideoCopy job;
  final Runnable updateJob =
      new Runnable() {
        public void run() {
          if (dialog == null || !dialog.isShowing()) return;
          if (job != null && job.done) {
            if (job.id.equals(id)) a.toast(a.getString(job.message));
            job = null;
          }
          refreshVideo();
          if (job != null) main.postDelayed(this, 400);
        }
      };

  PlaybackDialog(MainActivity activity) {
    a = activity;
    settings = a.cfg.copy();
    slot = a.slot();
    id = a.cfg.id[slot];
    body = a.row(true);
    body.setPadding(a.dp(16), a.dp(6), a.dp(16), a.dp(14));
  }

  void label(int text, boolean heading) {
    TextView t = a.text(a.getString(text), heading ? 15 : 12, heading ? a.TEXT : a.MUTED, heading);
    a.add(body, t, -1, -2, 0, heading ? 14 : 6);
  }

  LinearLayout line() {
    LinearLayout r = a.row(false);
    a.add(body, r, -1, 40, 0, 7);
    return r;
  }

  TextView button(LinearLayout row, int title, View.OnClickListener onClick) {
    TextView b = a.button(a.getString(title), onClick);
    a.add(row, b, 0, -1, 1, row.getChildCount() == 0 ? 0 : 5);
    return b;
  }

  void show() {
    LinearLayout host = a.row(true);
    host.setPadding(a.dp(5), a.dp(8), a.dp(5), a.dp(12));
    host.setBackground(a.shape(a.CARD, 20));
    TextView heading = a.text(a.getString(R.string.playback_title), 20, a.TEXT, true);
    heading.setPadding(a.dp(16), 0, 0, 0);
    LinearLayout header = a.row(false);
    header.setPadding(0, 0, a.dp(15), 0);
    a.add(host, header, -1, 38, 0, 0);
    heading.setSingleLine(true);
    heading.setHorizontallyScrolling(false);
    heading.setAutoSizeTextTypeUniformWithConfiguration(
        13, 20, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    a.add(header, heading, 0, -1, 1, 0);
    a.add(
        header,
        a.button(
            a.getString(R.string.system_wall) + "  ↓",
            v -> {
              ScrollView content = (ScrollView) host.getChildAt(1);
              content.smoothScrollTo(0, body.getHeight());
            }),
        138,
        34,
        0,
        6);
    ScrollView scroll = new ScrollView(a);
    scroll.addView(body);
    a.add(host, scroll, -1, 0, 1, 0);
    LinearLayout row = line();
    int[] names = {R.string.power_performance, R.string.power_balanced, R.string.power_save};
    for (int i = 0; i < 3; i++) {
      int rate = Playback.MODES[i];
      modes[i] =
          button(
              row,
              names[i],
              v -> {
                settings.preset(rate);
                sync();
              });
      modes[i].setSingleLine(false);
      modes[i].setMaxLines(2);
      modes[i].setPadding(a.dp(2), 0, a.dp(2), 0);
      modes[i].setText(a.getString(names[i]) + "\n" + rate + " FPS");
    }
    label(R.string.power_explain, false);
    LinearLayout idle = line();
    a.add(idle, a.text(a.getString(R.string.idle_label), 13, a.TEXT, true), 0, -1, .43f, 0);
    timeout = new Spinner(a);
    String[] labels = new String[Playback.TIMEOUTS.length];
    for (int i = 0; i < labels.length; i++) {
      int seconds = Playback.TIMEOUTS[i];
      labels[i] =
          seconds == 0
              ? a.getString(R.string.idle_off)
              : seconds < 60
                  ? a.getString(R.string.idle_secs, seconds)
                  : a.getString(R.string.idle_min, seconds / 60);
    }
    ArrayAdapter<String> times =
        new ArrayAdapter<String>(a, android.R.layout.simple_spinner_item, labels) {
          public View getView(int pos, View old, ViewGroup parent) {
            TextView t = (TextView) super.getView(pos, old, parent);
            t.setTextColor(a.TEXT);
            t.setHorizontallyScrolling(false);
            t.setAutoSizeTextTypeUniformWithConfiguration(
                10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
            return t;
          }
        };
    times.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    timeout.setAdapter(times);
    a.add(idle, timeout, 0, -1, .57f, 0);
    label(R.string.idle_explain, false);
    sync();

    if (VideoCopy.video(id)) {
      label(R.string.quality, true);
      description = a.text("", 12, a.MUTED, false);
      a.add(body, description, -1, -2, 0, 4);
      LinearLayout variants = line();
      original =
          button(
              variants,
              R.string.source_original,
              v -> {
                settings.lite[slot] = false;
                refreshVideo();
              });
      copy =
          button(
              variants,
              R.string.source_copy,
              v -> {
                settings.lite[slot] = true;
                refreshVideo();
              });
      LinearLayout tools = line();
      generate =
          button(
              tools,
              R.string.copy_new,
              v -> {
                if (job != null && !job.done) {
                  if (job.id.equals(id)) job.canceled = true;
                  return;
                }
                createCopy();
              });
      delete = button(tools, R.string.copy_delete, v -> deleteCopy());
      if (VideoCopy.current != null && !VideoCopy.current.done) job = VideoCopy.current;
      refreshVideo();
    }

    label(R.string.system_wall, true);
    label(R.string.system_note, false);
    LinearLayout system = line();
    button(system, R.string.system_choose, v -> pickWallpaper());
    button(system, R.string.system_clear, v -> confirmSystem(false));
    if (!settings.still[settings.slot(false)].isEmpty())
      button(line(), R.string.system_static, v -> confirmSystem(true));

    LinearLayout controls = a.row(false);
    controls.setPadding(a.dp(16), 0, a.dp(16), 0);
    a.add(host, controls, -1, 40, 0, 6);
    button(controls, R.string.cancel, v -> dialog.dismiss());
    TextView done =
        button(
            controls,
            R.string.power_done,
            v -> {
              a.cfg.fps = settings.fps;
              a.cfg.idleSeconds = Playback.TIMEOUTS[timeout.getSelectedItemPosition()];
              a.cfg.lite[slot] = settings.lite[slot] && VideoCopy.file(id).isFile();
              dialog.dismiss();
              a.sync();
            });
    a.style(done, true);
    dialog = showPanel(a, host);
    dialog.setOnDismissListener(
        d -> {
          main.removeCallbacks(updateJob);
          a.immersive();
        });
    if (job != null) main.post(updateJob);
  }

  static Dialog showPanel(MainActivity a, View host) {
    Dialog d = new Dialog(a);
    d.requestWindowFeature(Window.FEATURE_NO_TITLE);
    d.setContentView(host);
    Window w = d.getWindow();
    w.setBackgroundDrawableResource(android.R.color.transparent);
    w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    d.show();
    android.graphics.Rect r = a.getWindowManager().getCurrentWindowMetrics().getBounds();
    w.setLayout(
        Math.min(a.dp(548), r.width() - a.dp(20)), Math.min(a.dp(650), r.height() - a.dp(60)));
    w.setDimAmount(.65f);
    return d;
  }

  void sync() {
    for (int i = 0; i < modes.length; i++) a.style(modes[i], settings.fps == Playback.MODES[i]);
    for (int i = 0; i < Playback.TIMEOUTS.length; i++)
      if (Playback.TIMEOUTS[i] == settings.idleSeconds) timeout.setSelection(i);
  }

  void refreshVideo() {
    if (original == null) return;
    File f = VideoCopy.file(id);
    boolean made = f.isFile(), running = job != null && !job.done;
    boolean frozen = !settings.still[slot].isEmpty();
    description.setText(
        running
            ? a.getString(R.string.copy_busy, job.progress)
            : frozen
                ? a.getString(R.string.copy_frozen)
                : made
                    ? Library.title(id) + "  ·  " + Formatter.formatShortFileSize(a, f.length())
                    : a.getString(R.string.copy_hint));
    if (!made) settings.lite[slot] = false;
    a.style(original, !settings.lite[slot]);
    a.style(copy, settings.lite[slot]);
    original.setEnabled(!frozen);
    copy.setEnabled(made && !frozen);
    copy.setAlpha(copy.isEnabled() ? 1f : .45f);
    delete.setVisibility(made && !running ? View.VISIBLE : View.GONE);
    generate.setVisibility(!made || running ? View.VISIBLE : View.GONE);
    generate.setEnabled(!running || job.id.equals(id));
    generate.setText(running ? R.string.copy_cancel : R.string.copy_new);
  }

  void createCopy() {
    new AlertDialog.Builder(a)
        .setTitle(R.string.copy_new)
        .setItems(
            new String[] {"1920 px  ·  MP4", "1280 px  ·  MP4", "960 px  ·  MP4", "640 px  ·  MP4"},
            (d, i) -> {
              int limit = new int[] {1920, 1280, 960, 640}[i];
              new AlertDialog.Builder(a)
                  .setMessage(R.string.copy_make)
                  .setNegativeButton(R.string.cancel, null)
                  .setPositiveButton(
                      R.string.copy_new,
                      (dlg, n) -> {
                        job = VideoCopy.start(id, limit);
                        main.post(updateJob);
                      })
                  .show();
            })
        .setNegativeButton(R.string.cancel, null)
        .show();
  }

  void deleteCopy() {
    for (Config cfg : new Config[] {a.cfg, Config.read()})
      for (int i = 0; i < 3; i++)
        if (cfg.id[i].equals(id) && cfg.lite[i]) {
          a.toast(a.getString(R.string.copy_used));
          return;
        }
    new AlertDialog.Builder(a)
        .setMessage(R.string.copy_confirm)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(
            R.string.remove,
            (d, n) -> {
              if (!VideoCopy.file(id).delete()) a.toast(a.getString(R.string.copy_write_error));
              refreshVideo();
            })
        .show();
  }

  void pickWallpaper() {
    try {
      a.startActivity(new Intent(Intent.ACTION_SET_WALLPAPER));
      dialog.dismiss();
    } catch (ActivityNotFoundException | SecurityException ex) {
      try {
        a.startActivity(new Intent("android.settings.WALLPAPER_SETTINGS"));
        dialog.dismiss();
      } catch (ActivityNotFoundException | SecurityException absent) {
        a.toast(a.getString(R.string.system_error));
      }
    }
  }

  void confirmSystem(boolean useFrame) {
    new AlertDialog.Builder(a)
        .setMessage(useFrame ? R.string.system_static_warn : R.string.system_clear_warn)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(
            R.string.system_apply,
            (d, n) -> {
              dialog.dismiss();
              new Thread(
                      () -> {
                        Bitmap bitmap = null;
                        try {
                          WallpaperManager wm = WallpaperManager.getInstance(a);
                          if (!wm.isWallpaperSupported() || !wm.isSetWallpaperAllowed())
                            throw new IOException();
                          if (useFrame) {
                            bitmap = FrameStore.primary(settings);
                            if (wm.setBitmap(bitmap, null, false, WallpaperManager.FLAG_SYSTEM)
                                == 0) throw new IOException();
                          } else wm.clear(WallpaperManager.FLAG_SYSTEM);
                          main.post(() -> a.toast(a.getString(R.string.system_done)));
                        } catch (Exception | OutOfMemoryError e) {
                          main.post(() -> a.toast(a.getString(R.string.system_error)));
                        } finally {
                          if (bitmap != null) bitmap.recycle();
                        }
                      },
                      "DuoSystemWallpaper")
                  .start();
            })
        .show();
  }
}
