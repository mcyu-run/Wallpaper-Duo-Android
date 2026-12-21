package dev.thor.duo;

import static dev.thor.duo.Library.*;

import android.app.*;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.*;

public final class MainActivity extends Activity {
  final int BG = 0xff0b1118,
      CARD = 0xff151f2b,
      SOFT = 0xff233141,
      MINT = 0xff91f1cd,
      TEXT = 0xffeff6ff,
      MUTED = 0xff9baec3,
      INK = 0xff092822;
  final Map<String, String> reports = new HashMap<>();
  final Map<String, Scene.Entry[]> availableLayers = new HashMap<>();
  TextView layerButton, freeze;
  boolean capturing;
  final Set<String> invalid = new HashSet<>();
  final int[] rates = {15, 30, 60};
  int target = 1, importSlot, crop;
  TextView allCrop, topCrop, bottomCrop;
  LinearLayout cropOptions;
  TextView singleStatus;
  final TextView[] turns = new TextView[2];

  void flipPreview(int index) {
    PanelLayout.Panel actual = Screens.current.resolve(cfg).panel(index == 1);
    int direction = actual.portrait() ? PanelLayout.LANDSCAPE : PanelLayout.PORTRAIT;
    cfg.previewOrientation[index] = cfg.previewOrientation[index] == 0 ? direction : 0;
    sync();
    if (cfg.previewOrientation[index] != 0) toast(getString(R.string.orientation_tip));
  }

  boolean single() {
    return !Screens.current.dual(cfg, true);
  }

  int editSlot() {
    int role = single() ? cfg.slot(false) : cfg.linked ? crop : target;
    return Screens.current.preview(cfg).cropIndex(role, !single());
  }

  boolean syncing, busy;
  Config cfg;
  Monitor monitor;
  TextView linked, independent, upper, lower, item, info, motion, apply;
  TextView[] ratesUI = new TextView[3], nums = new TextView[4];
  SeekBar[] bars = new SeekBar[4];
  LinearLayout screens;
  View gapRow;

  int dp(int n) {
    return Math.round(getResources().getDisplayMetrics().density * n);
  }

  LinearLayout row(boolean vert) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(vert ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
    v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  LinearLayout.LayoutParams lp(int w, int h, float weight) {
    return new LinearLayout.LayoutParams(w > 0 ? dp(w) : w, h > 0 ? dp(h) : h, weight);
  }

  void add(LinearLayout parent, View v, int w, int h, float weight, int before) {
    LinearLayout.LayoutParams p = lp(w, h, weight);
    if (parent.getOrientation() == LinearLayout.VERTICAL) p.topMargin = dp(before);
    else p.leftMargin = dp(before);
    parent.addView(v, p);
  }

  GradientDrawable shape(int color, int radius) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    return d;
  }

  TextView text(String str, int size, int color, boolean bold) {
    TextView v = new TextView(this);
    v.setText(str);
    v.setTextSize(size);
    v.setTextColor(color);
    v.setGravity(Gravity.CENTER_VERTICAL);
    v.setIncludeFontPadding(false);
    if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    return v;
  }

  void style(TextView v, boolean active) {
    GradientDrawable d = shape(active ? MINT : SOFT, 11);
    v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4481ccfc), d, null));
    v.setTextColor(active ? INK : TEXT);
    v.setFocusable(true);
  }

  TextView button(String s, View.OnClickListener click) {
    TextView v = text(s, 14, TEXT, true);
    v.setGravity(Gravity.CENTER);
    v.setSingleLine(true);
    v.setHorizontallyScrolling(false);
    v.setAutoSizeTextTypeUniformWithConfiguration(
        10, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    v.setEllipsize(TextUtils.TruncateAt.END);
    style(v, false);
    v.setPadding(dp(7), 0, dp(7), 0);
    v.setOnClickListener(click);
    return v;
  }

  void immersive() {
    WindowInsetsController c = getWindow().getInsetsController();
    if (c != null) {
      c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
      c.hide(WindowInsets.Type.systemBars());
    }
  }

  @Override
  protected void attachBaseContext(Context base) {
    super.attachBaseContext(AppLanguage.localized(base));
  }

  @Override
  protected void onSaveInstanceState(Bundle state) {
    super.onSaveInstanceState(state);
    cfg.putDraft(state);
    state.putInt("target", target);
    state.putInt("crop", crop);
    state.putInt("importSlot", importSlot);
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    init(this);
    Screens.refresh();
    cfg = Config.restore(state);
    if (state != null) {
      target = state.getInt("target", 1);
      crop = state.getInt("crop");
      importSlot = state.getInt("importSlot");
    }
    getWindow().setDecorFitsSystemWindows(false);
    LinearLayout root = createEditor();
    setContentView(root);
    immersive();
    sync();
    if (state == null) receive(getIntent());
  }

  private LinearLayout createEditor() {
    android.content.res.Configuration metrics = getResources().getConfiguration();
    boolean compact =
        metrics.screenHeightDp > metrics.screenWidthDp
            || (metrics.screenWidthDp < 640 && metrics.screenHeightDp >= 520);
    LinearLayout root = row(compact);
    root.setBackgroundColor(BG);
    root.setPadding(dp(16), dp(12), dp(16), dp(12));
    LinearLayout left = row(true);
    if (compact) add(root, left, -1, 0, .40f, 0);
    else add(root, left, 0, -1, .405f, 0);
    LinearLayout title = row(false);
    add(left, title, -1, 35, 0, 0);
    ImageView icon = new ImageView(this);
    icon.setImageResource(R.drawable.duo);
    add(title, icon, 31, 31, 0, 0);
    TextView name = text(getString(R.string.app_name), 18, TEXT, true);
    name.setSingleLine(true);
    name.setAutoSizeTextTypeUniformWithConfiguration(
        10, 18, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    add(title, name, 0, -1, 1, 6);
    add(
        title,
        button(getString(R.string.screens), v -> new ScreenDialog(this).show()),
        68,
        35,
        0,
        5);
    add(title, button(getString(R.string.device_preview), v -> preview()), 75, 35, 0, 4);
    monitor = new Monitor(this);
    add(left, monitor, -1, 0, 1, 9);
    LinearLayout angles = row(false);
    add(left, angles, -1, 36, 0, 4);
    for (int i = 0; i < 2; i++) {
      final int index = i;
      turns[i] = button("", v -> flipPreview(index));
      turns[i].setTooltipText(getString(R.string.orientation_tip));
      turns[i].setPadding(dp(2), 0, dp(2), 0);
      add(angles, turns[i], 0, -1, 1, i * 6);
    }
    LinearLayout right = row(true);
    if (compact) add(root, right, -1, 0, .60f, 8);
    else add(root, right, 0, -1, .595f, 18);
    addControls(right);
    return root;
  }

  private void addControls(LinearLayout right) {
    LinearLayout top = row(false);
    add(right, top, -1, 42, 0, 0);
    linked =
        button(
            getString(R.string.linked),
            v -> {
              cfg.linked = true;
              sync();
            });
    independent =
        button(
            getString(R.string.independent),
            v -> {
              cfg.linked = false;
              sync();
            });
    singleStatus = text("", 15, MINT, true);
    singleStatus.setSingleLine(true);
    singleStatus.setAutoSizeTextTypeUniformWithConfiguration(
        10, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP);
    add(top, singleStatus, 0, -1, 1, 0);
    add(top, linked, 0, -1, 1, 0);
    add(top, independent, 0, -1, 1, 6);
    add(
        top,
        button(
            getString(R.string.language),
            v -> {
              if (busy) toast(getString(R.string.save_first));
              else AppLanguage.show(this);
            }),
        90,
        -1,
        0,
        10);
    add(top, button(getString(R.string.help), v -> help()), 77, -1, 0, 6);
    ScrollView scroll = new ScrollView(this);
    scroll.setFillViewport(false);
    scroll.setVerticalScrollBarEnabled(true);
    scroll.setBackground(shape(CARD, 17));
    add(right, scroll, -1, 0, 1, 10);
    LinearLayout body = row(true);
    body.setPadding(dp(14), dp(12), dp(14), dp(12));
    scroll.addView(body);
    screens = row(false);
    add(body, screens, -1, 38, 0, 0);
    upper =
        button(
            getString(R.string.primary_screen),
            v -> {
              target = 1;
              sync();
            });
    lower =
        button(
            getString(R.string.secondary_screen),
            v -> {
              target = 2;
              sync();
            });
    add(screens, upper, 0, -1, 1, 0);
    add(screens, lower, 0, -1, 1, 6);
    LinearLayout source = row(false);
    add(body, source, -1, 40, 0, 6);
    item = button("", v -> choose());
    item.setGravity(Gravity.CENTER_VERTICAL);
    item.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
    item.setTextSize(14);
    add(source, item, 0, -1, 1, 0);
    add(source, button(getString(R.string.import_file), v -> pick(false)), 103, -1, 0, 7);
    add(source, button(getString(R.string.import_folder), v -> pick(true)), 84, -1, 0, 7);
    info = text("", 12, MINT, false);
    info.setMaxLines(3);
    LinearLayout details = row(false);
    add(body, details, -1, -2, 0, 6);
    add(details, info, 0, -2, 1, 0);
    layerButton = button(getString(R.string.layer_button), v -> editLayers());
    add(details, layerButton, 68, 34, 0, 5);
    freeze = button(getString(R.string.freeze), v -> freezeFrame());
    add(details, freeze, 80, 34, 0, 5);
    LinearLayout opts = row(false);
    add(body, opts, -1, 38, 0, 13);
    cropOptions = row(false);
    add(opts, cropOptions, 0, -1, 1, 0);
    allCrop =
        button(
            getString(R.string.both),
            v -> {
              crop = 0;
              sync();
            });
    topCrop =
        button(
            getString(R.string.top_only),
            v -> {
              crop = 3;
              sync();
            });
    bottomCrop =
        button(
            getString(R.string.bottom_only),
            v -> {
              crop = 4;
              sync();
            });
    add(cropOptions, allCrop, 0, -1, 1, 0);
    add(cropOptions, topCrop, 0, -1, 1, 5);
    add(cropOptions, bottomCrop, 0, -1, 1, 5);
    add(
        opts,
        button(
            getString(R.string.reset_crop),
            v -> {
              int index = editSlot();
              cfg.resetCrop(index);
              if (!single() && PanelLayout.role(index) == 0) {
                PanelLayout layout = Screens.current.preview(cfg);
                cfg.resetCrop(layout.cropIndex(3, true));
                cfg.resetCrop(layout.cropIndex(4, true));
              }
              sync();
            }),
        86,
        -1,
        0,
        8);
    addCropSliders(body);
    addPlayback(body);
    addActions(right);
  }

  private void addCropSliders(LinearLayout body) {
    for (int i = 0; i < 4; i++) {
      final int k = i;
      LinearLayout bar = row(false);
      add(body, bar, -1, 38, 0, 0);
      if (k == 3) gapRow = bar;
      add(
          bar,
          text(
              new String[] {
                    getString(R.string.zoom),
                    getString(R.string.horizontal),
                    getString(R.string.vertical),
                    getString(R.string.hinge)
                  }
                  [k],
              13,
              MUTED,
              false),
          64,
          -1,
          0,
          0);
      SeekBar b = new SeekBar(this);
      bars[k] = b;
      b.setMax(k == 0 ? 160 : k == 3 ? 2000 : 2048);
      b.setProgressTintList(ColorStateList.valueOf(MINT));
      b.setThumbTintList(ColorStateList.valueOf(MINT));
      b.setOnSeekBarChangeListener(
          new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar b, int pos, boolean user) {
              if (syncing || !user) return;
              int n = editSlot();
              if (k == 0) cfg.zoom[n] = pos + (PanelLayout.fine(n) ? 50 : 100);
              if (k == 1) cfg.x[n] = pos - 1024;
              if (k == 2) cfg.y[n] = pos - 1024;
              if (k == 3) cfg.gap = pos;
              updateCrop();
            }

            public void onStartTrackingTouch(SeekBar b) {}

            public void onStopTrackingTouch(SeekBar b) {}
          });
      add(bar, b, 0, -1, 1, 0);
      nums[k] = text("", 13, TEXT, true);
      nums[k].setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
      add(bar, nums[k], 56, -1, 0, 0);
    }
  }

  private void addPlayback(LinearLayout body) {
    LinearLayout perf = row(false);
    add(body, perf, -1, 38, 0, 7);
    add(perf, text(getString(R.string.fps), 13, MUTED, false), 56, -1, 0, 0);
    for (int n = 0; n < 3; n++) {
      final int f = rates[n];
      ratesUI[n] =
          button(
              "" + f,
              v -> {
                cfg.fps = f;
                sync();
              });
      add(perf, ratesUI[n], 0, -1, 1, 5);
    }
    motion =
        button(
            "",
            v -> {
              cfg.motion = !cfg.motion;
              sync();
            });
    add(perf, motion, 98, -1, 0, 10);
  }

  private void addActions(LinearLayout right) {
    LinearLayout actions = row(false);
    add(right, actions, -1, 45, 0, 10);
    add(
        actions,
        button(
            getString(R.string.playback_settings),
            v -> {
              if (!busy && !capturing) new PlaybackDialog(this).show();
            }),
        0,
        -1,
        .30f,
        0);
    add(actions, button(getString(R.string.save), v -> save(false)), 0, -1, .27f, 6);
    apply = button(getString(R.string.apply), v -> save(true));
    style(apply, true);
    add(actions, apply, 0, -1, .43f, 6);
  }

  Dialog full;
  ScreenDialog screenDialog;
  Presentation secondary;

  void preview() {
    android.hardware.display.DisplayManager dm =
        getSystemService(android.hardware.display.DisplayManager.class);
    Screens.Device selected = Screens.current.find(cfg.secondaryName);
    Display external = selected == null ? null : dm.getDisplay(selected.id);
    boolean one = single();
    if (!one
        && external != null
        && getDisplay() != null
        && external.getDisplayId() == getDisplay().getDisplayId()) {
      toast(getString(R.string.preview_primary));
      return;
    }
    if (!one && external == null) {
      toast(getString(R.string.no_lower));
      return;
    }
    try {
      full = new Dialog(this, android.R.style.Theme_Material_NoActionBar_Fullscreen);
      secondary =
          one
              ? null
              : new Presentation(
                  this, external, android.R.style.Theme_Material_NoActionBar_Fullscreen);
      full.setOnDismissListener(
          v -> {
            if (secondary != null) secondary.dismiss();
            secondary = null;
            full = null;
            if (!isFinishing() && !isDestroyed()) {
              monitor.visibility(true);
              immersive();
            }
          });
      full.setContentView(panel(this, false));
      if (secondary != null) secondary.setContentView(panel(secondary.getContext(), true));
      if (secondary != null)
        secondary.setOnDismissListener(
            v -> {
              if (full != null && full.isShowing()) full.dismiss();
            });
      monitor.visibility(false);
      if (secondary != null) secondary.show();
      full.show();
      for (Dialog d : new Dialog[] {full, secondary}) {
        if (d == null) continue;
        d.getWindow().setLayout(-1, -1);
        d.getWindow().setDecorFitsSystemWindows(false);
        WindowInsetsController w = d.getWindow().getInsetsController();
        if (w != null) w.hide(WindowInsets.Type.systemBars());
      }
    } catch (Exception e) {
      if (full != null) full.dismiss();
      if (secondary != null) secondary.dismiss();
      monitor.visibility(true);
      toast(getString(R.string.preview_error, e.getMessage()));
    }
  }

  View panel(Context c, boolean bottom) {
    TextureView v = new TextureView(c);
    Hub.Panel p = new Hub.Panel(bottom, true, null);
    v.setOnClickListener(
        q -> {
          if (full != null) full.dismiss();
        });
    v.setSurfaceTextureListener(
        new TextureView.SurfaceTextureListener() {
          public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
            Hub.instance.attach(p, new Surface(st), true);
          }

          public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
            Hub.instance.visible(p, true);
          }

          public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
            Hub.instance.detach(p, st::release);
            return false;
          }

          public void onSurfaceTextureUpdated(SurfaceTexture st) {}
        });
    return v;
  }

  void help() {
    new AlertDialog.Builder(this)
        .setTitle(getString(R.string.help_title))
        .setMessage(getString(R.string.help_body))
        .setPositiveButton(getString(R.string.ok), null)
        .show();
  }

  int slot() {
    return single() ? cfg.slot(false) : cfg.linked ? 0 : target;
  }

  final java.util.Map<String, float[]> sourceSizes = new java.util.HashMap<>();
  PanelLayout.PanLimits panLimits = new PanelLayout.PanLimits();

  private void updatePanLimits(PanelLayout layout, int index) {
    panLimits = new PanelLayout.PanLimits();
    boolean pair = !single(), linked = pair && cfg.linked;
    boolean local = PanelLayout.fine(index);
    float[] size = sourceSizes.get(cfg.key(slot()));
    if (size != null) {
      PanelLayout.Crop frame = new PanelLayout.Crop();
      for (int i = 0; i < (pair ? 2 : 1); i++) {
        boolean lower = i == 1;
        int base = layout.cropIndex(cfg.slot(lower), pair);
        int perScreen = layout.cropIndex(lower ? 4 : 3, pair);
        if ((local ? perScreen : base) != index) continue;
        layout.frame(
            frame,
            lower,
            linked,
            size[0],
            size[1],
            cfg.zoom[base] * .01f,
            cfg.x[base] / 1024f,
            cfg.y[base] / 1024f,
            cfg.zoom[perScreen] * .01f,
            cfg.x[perScreen] / 1024f,
            cfg.y[perScreen] / 1024f,
            panLimits,
            local);
      }
      cfg.x[index] = (int) panLimits.x.clamp(cfg.x[index]);
      cfg.y[index] = (int) panLimits.y.clamp(cfg.y[index]);
    }
    setPanRange(bars[1], panLimits.x);
    setPanRange(bars[2], panLimits.y);
  }

  private void setPanRange(SeekBar bar, PanelLayout.PanAxis axis) {
    bar.setMin(0);
    bar.setMax(axis.max + 1024);
    bar.setMin(axis.min + 1024);
    bar.setEnabled(axis.movable);
  }

  void updateCrop() {
    syncing = true;
    int n = editSlot();
    bars[0].setMax(PanelLayout.fine(n) ? 210 : 160);
    PanelLayout layout = Screens.current.preview(cfg);
    updatePanLimits(layout, n);
    int[] vals = {cfg.zoom[n], cfg.x[n], cfg.y[n], Math.round(layout.gap * 10)};
    for (int k = 0; k < 4; k++) {
      bars[k].setProgress(
          vals[k] + (k == 0 ? (PanelLayout.fine(n) ? -50 : -100) : k == 3 ? 0 : 1024));
      nums[k].setText(
          k == 3
              ? getString(R.string.gap_value, layout.gap)
              : k == 0 ? getString(R.string.zoom_value, vals[k]) : Integer.toString(vals[k]));
    }
    syncing = false;
    monitor.mode(cfg.linked, layout, single());
    Hub.instance.settings(cfg, false);
  }

  void sync() {
    PanelLayout real = Screens.current.resolve(cfg);
    for (int i = 0; i < 2; i++) {
      PanelLayout.Panel panel = real.panel(i == 1);
      if (panel.oriented(cfg.previewOrientation[i]) == panel) cfg.previewOrientation[i] = 0;
    }
    PanelLayout layout = Screens.current.preview(cfg);
    for (int i = 0; i < 2; i++) {
      boolean first = (i == 0) ^ cfg.reverse;
      int caption =
          cfg.horizontal
              ? (first ? R.string.left_only : R.string.right_only)
              : (first ? R.string.top_only : R.string.bottom_only);
      String location = getString(caption);
      PanelLayout.Panel panel = layout.panel(i == 1);
      boolean simulated = cfg.previewOrientation[i] != 0;
      String side = single() ? getString(R.string.single_mode) : location;
      turns[i].setText(
          getString(
              R.string.orientation_label,
              side,
              getString(panel.portrait() ? R.string.portrait : R.string.landscape),
              getString(simulated ? R.string.simulation : R.string.orientation_auto)));
      style(turns[i], simulated);
      turns[i].setVisibility(
          (i == 1 && single()) || panel.width == panel.height ? View.GONE : View.VISIBLE);
      (i == 0 ? upper : lower)
          .setText(getString(R.string.panel_summary, location, panel.width, panel.height));
      (i == 0 ? topCrop : bottomCrop).setText(location);
      monitor.getChildAt(i).setContentDescription(getString(R.string.accessible_panel, location));
    }
    boolean one = single();
    singleStatus.setText(
        getString(
            R.string.panel_summary,
            getString(R.string.single_mode),
            layout.main.width,
            layout.main.height));
    singleStatus.setVisibility(one ? View.VISIBLE : View.GONE);
    linked.setVisibility(one ? View.GONE : View.VISIBLE);
    independent.setVisibility(one ? View.GONE : View.VISIBLE);
    cropOptions.setVisibility(!one && cfg.linked ? View.VISIBLE : View.GONE);
    style(allCrop, crop == 0);
    style(topCrop, crop == 3);
    style(bottomCrop, crop == 4);
    style(linked, cfg.linked);
    style(independent, !cfg.linked);
    screens.setVisibility(one || cfg.linked ? View.GONE : View.VISIBLE);
    gapRow.setVisibility(!one && cfg.linked ? View.VISIBLE : View.GONE);
    style(upper, target == 1);
    style(lower, target == 2);
    for (int n = 0; n < 3; n++) style(ratesUI[n], rates[n] == cfg.fps);
    motion.setText(cfg.motion ? getString(R.string.motion_on) : getString(R.string.motion_off));
    style(motion, cfg.motion);
    String id = cfg.id[slot()];
    item.setText("  " + title(id) + "   ▾");
    status();
    updateCrop();
  }

  void editLayers() {
    String id = cfg.id[slot()];
    Scene.Entry[] entries = availableLayers.get(id);
    if (busy || entries == null || entries.length == 0) return;
    boolean[] checked = new boolean[entries.length];
    String[] labels = new String[entries.length];
    Set<String> before = new HashSet<>(cfg.hidden);
    for (int i = 0; i < entries.length; i++) {
      checked[i] = !cfg.hidden.contains(entries[i].key);
      labels[i] = entries[i].label(this);
    }
    Runnable cancel =
        () -> {
          cfg.hidden.clear();
          cfg.hidden.addAll(before);
          Hub.instance.settings(cfg, false);
        };
    new AlertDialog.Builder(this)
        .setTitle(R.string.layer_dialog)
        .setMultiChoiceItems(
            labels,
            checked,
            (dialog, index, on) -> {
              if (on) cfg.hidden.remove(entries[index].key);
              else cfg.hidden.add(entries[index].key);
              Hub.instance.settings(cfg, false);
            })
        .setNeutralButton(
            R.string.layer_restore,
            (dialog, which) -> {
              for (Scene.Entry layer : entries) cfg.hidden.remove(layer.key);
              Hub.instance.settings(cfg, false);
            })
        .setOnCancelListener(dialog -> cancel.run())
        .setNegativeButton(R.string.cancel, (dialog, which) -> cancel.run())
        .setPositiveButton(R.string.layer_done, null)
        .show();
  }

  void report(String id, String msg, boolean valid, Scene.Entry[] entries, float w, float h) {
    if (isDestroyed() || isFinishing()) return;
    if (valid && w > 0 && h > 0) sourceSizes.put(id, new float[] {w, h});
    else sourceSizes.remove(id);
    if (id.equals(cfg.key(slot()))) updateCrop();
    availableLayers.put(id, entries);
    reports.put(id, msg);
    if (valid) invalid.remove(id);
    else invalid.add(id);
    status();
  }

  void freezeFrame() {
    int index = slot();
    if (capturing || busy) return;
    if (!cfg.still[index].isEmpty()) {
      String old = cfg.still[index];
      cfg.still[index] = "";
      FrameStore.discardUnused(old, cfg);
      sync();
      return;
    }
    String original = cfg.key(index);
    if (!reports.containsKey(original) || invalid.contains(original)) {
      toast(getString(R.string.wait_preview));
      return;
    }
    capturing = true;
    status();
    FrameStore.capture(
        cfg,
        index,
        key ->
            runOnUiThread(
                () -> {
                  capturing = false;
                  if (isDestroyed() || isFinishing() || !original.equals(cfg.key(index))) {
                    FrameStore.discardUnused(key, cfg);
                    return;
                  }
                  if (key == null) {
                    status();
                    toast(getString(R.string.freeze_bad));
                    return;
                  }
                  cfg.still[index] = key;
                  sync();
                  toast(getString(R.string.static_done));
                }));
  }

  void status() {
    String id = cfg.key(slot());
    boolean held = !cfg.still[slot()].isEmpty();
    freeze.setText(held ? R.string.unfreeze : R.string.freeze);
    freeze.setEnabled(
        !busy && !capturing && (held || (reports.containsKey(id) && !invalid.contains(id))));
    freeze.setAlpha(freeze.isEnabled() ? 1f : .5f);
    style(freeze, held);
    Scene.Entry[] entries = availableLayers.get(id);
    layerButton.setVisibility(
        !busy && entries != null && entries.length > 0 ? View.VISIBLE : View.GONE);
    info.setTextColor(invalid.contains(id) ? 0xffff9d88 : MINT);
    info.setText(
        capturing
            ? getString(R.string.freezing)
            : busy
                ? getString(R.string.importing)
                : held && !invalid.contains(id)
                    ? getString(R.string.frozen)
                    : reports.getOrDefault(id, getString(R.string.loading)));
  }

  void toast(String s) {
    Toast.makeText(this, s, Toast.LENGTH_LONG).show();
  }

  void save(boolean set) {
    if (busy || capturing) return;
    for (boolean bottom : new boolean[] {false, true}) {
      if (bottom && single()) break;
      String id = cfg.key(cfg.slot(bottom));
      if (!reports.containsKey(id) || invalid.contains(id)) {
        toast(getString(R.string.wait_preview));
        return;
      }
    }
    Config before = Config.read();
    cfg.save();
    Hub.instance.settings(cfg, true);
    for (String previous : before.still) FrameStore.discardUnused(previous, cfg);
    if (!set) {
      toast(getString(R.string.saved));
      return;
    }
    try {
      startActivity(
          new Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
              .putExtra(
                  WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
                  new ComponentName(this, DuoService.class)));
    } catch (ActivityNotFoundException e) {
      try {
        startActivity(new Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER));
      } catch (Exception err) {
        toast(getString(R.string.select_service));
      }
    }
  }

  void choose() {
    if (!busy && !capturing) new Gallery(this).show();
  }

  void select(String id) {
    int source = slot();
    if (!cfg.id[source].equals(id)) {
      String old = cfg.still[source];
      cfg.id[source] = id;
      cfg.resetSource(source);
      FrameStore.discardUnused(old, cfg);
    }
    crop = 0;
    sync();
  }

  void pick(boolean folder) {
    if (busy) return;
    importSlot = slot();
    Intent i = new Intent(folder ? Intent.ACTION_OPEN_DOCUMENT_TREE : Intent.ACTION_OPEN_DOCUMENT);
    if (!folder) i.addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
    try {
      startActivityForResult(i, folder ? 2 : 1);
    } catch (ActivityNotFoundException e) {
      toast(getString(R.string.no_picker));
    }
  }

  protected void onActivityResult(int request, int result, Intent data) {
    super.onActivityResult(request, result, data);
    if (result != RESULT_OK || data == null || data.getData() == null) return;
    beginImport(data.getData(), request == 2, false);
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    receive(intent);
  }

  void receive(Intent intent) {
    if (intent == null || !Intent.ACTION_SEND.equals(intent.getAction())) return;
    Object o = intent.getParcelableExtra(Intent.EXTRA_STREAM);
    if (!(o instanceof Uri)
        && intent.getClipData() != null
        && intent.getClipData().getItemCount() > 0) o = intent.getClipData().getItemAt(0).getUri();
    if (!(o instanceof Uri) || !"content".equals(((Uri) o).getScheme())) {
      toast(getString(R.string.share_file));
      return;
    }
    Uri uri = (Uri) o;
    if (busy) {
      toast(getString(R.string.busy));
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle(getString(R.string.share_title))
        .setMessage(getString(R.string.share_body))
        .setNegativeButton(getString(R.string.cancel), null)
        .setPositiveButton(
            getString(R.string.import_action),
            (d, k) -> {
              importSlot = slot();
              beginImport(uri, false, true);
            })
        .show();
  }

  void beginImport(Uri u, boolean folder, boolean shared) {
    if (busy) return;
    final int destination = importSlot;
    final String preferred = cfg.id[destination];
    busy = true;
    status();
    new Thread(
            () -> {
              try {
                Library.ImportResult result = install(u, folder, shared, preferred);
                runOnUiThread(
                    () -> {
                      if (!isDestroyed()) {
                        busy = false;
                        if (!cfg.id[destination].equals(result.id)) {
                          String old = cfg.still[destination];
                          cfg.id[destination] = result.id;
                          crop = 0;
                          cfg.resetSource(destination);
                          FrameStore.discardUnused(old, cfg);
                        }
                        if (result.duplicate)
                          toast(getString(R.string.duplicate_import, title(result.id)));
                        sync();
                      }
                    });
              } catch (Exception | OutOfMemoryError e) {
                runOnUiThread(
                    () -> {
                      if (!isDestroyed()) {
                        busy = false;
                        toast(getString(R.string.import_error, e.getMessage()));
                        status();
                      }
                    });
              }
            },
            "DuoImport")
        .start();
  }

  final Runnable screenChange =
      () -> {
        if (!isFinishing() && !isDestroyed() && monitor != null) {
          sync();
          if (full != null && full.isShowing() && single() != (secondary == null)) full.dismiss();
          if (screenDialog != null) {
            screenDialog.refreshTargets();
            screenDialog.hints();
          }
        }
      };

  @Override
  protected void onStart() {
    super.onStart();
    Screens.update = screenChange;
    sync();
  }

  @Override
  protected void onResume() {
    super.onResume();
    Screens.refresh();
    immersive();
    if (monitor != null) monitor.visibility(true);
  }

  protected void onPause() {
    if (full != null && full.isShowing()) full.dismiss();
    if (monitor != null) monitor.visibility(false);
    super.onPause();
  }

  protected void onStop() {
    super.onStop();
    if (Screens.update == screenChange) Screens.update = null;
    if (monitor != null) monitor.visibility(false);
  }

  @Override
  protected void onDestroy() {
    if (isFinishing() && cfg != null) {
      Config saved = Config.read();
      for (String still : cfg.still) FrameStore.discardUnused(still, saved);
    }
    super.onDestroy();
  }

  public void onWindowFocusChanged(boolean has) {
    super.onWindowFocusChanged(has);
    if (has) immersive();
  }
}
