package dev.thor.duo;

import static dev.thor.duo.Library.*;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

final class Gallery extends BaseAdapter {
  final MainActivity a;
  final List<MediaInfo> items = new ArrayList<>(), shown = new ArrayList<>();
  final ExecutorService worker = Executors.newSingleThreadExecutor();
  final TextView[] tabs = new TextView[4];
  final int[] tints = {0, 0xff8fe8c9, 0xffb6b8ff, 0xff91ccff};
  int kind;
  String query = "";
  Dialog dialog;
  TextView count;
  GridView grid;

  Gallery(MainActivity a) {
    this.a = a;
  }

  void show() {
    LinearLayout content = a.row(true);
    content.setPadding(a.dp(16), a.dp(12), a.dp(16), a.dp(12));
    content.setBackground(a.shape(a.CARD, 20));
    LinearLayout title = a.row(false);
    a.add(content, title, -1, 40, 0, 0);
    a.add(title, a.text(a.getString(R.string.library), 20, a.TEXT, true), 0, -1, 1, 0);
    a.add(title, a.button(a.getString(R.string.close), v -> dialog.dismiss()), 72, 34, 0, 6);

    EditText search = new EditText(a);
    search.setHint(R.string.library_search);
    search.setContentDescription(a.getString(R.string.library_search));
    search.setTextSize(14);
    search.setTextColor(a.TEXT);
    search.setHintTextColor(a.MUTED);
    search.setSingleLine(true);
    search.setBackground(a.shape(a.BG, 12));
    search.setPadding(a.dp(14), 0, a.dp(12), 0);
    search.setImeOptions(
        android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
    a.add(content, search, -1, 39, 0, 7);
    LinearLayout filter = a.row(false);
    a.add(content, filter, -1, 34, 0, 9);
    for (int i = 0; i < 4; i++) {
      int n = i;
      tabs[i] =
          a.button(
              a.getString(MediaInfo.TYPES[i]),
              v -> {
                kind = n;
                filter();
              });
      a.add(filter, tabs[i], 0, -1, 1, i == 0 ? 0 : 5);
    }
    count = a.text(a.getString(R.string.lib_loading), 12, a.MUTED, false);
    a.add(content, count, -1, 28, 0, 2);
    grid = new GridView(a);
    grid.setNumColumns(a.getResources().getConfiguration().screenWidthDp >= 700 ? 2 : 1);
    grid.setHorizontalSpacing(a.dp(9));
    grid.setVerticalSpacing(a.dp(9));
    grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
    grid.setAdapter(this);
    grid.setOnItemClickListener((v, cell, pos, key) -> use(shown.get(pos)));
    grid.setOnItemLongClickListener(
        (v, cell, pos, key) -> {
          details(shown.get(pos));
          return true;
        });
    a.add(content, grid, -1, 0, 1, 0);
    dialog = PlaybackDialog.showPanel(a, content);
    android.graphics.Rect r = a.getWindowManager().getCurrentWindowMetrics().getBounds();
    dialog
        .getWindow()
        .setLayout(
            Math.min(a.dp(796), r.width() - a.dp(18)), Math.min(a.dp(720), r.height() - a.dp(54)));
    dialog
        .getWindow()
        .setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    dialog.setOnDismissListener(
        d -> {
          worker.shutdownNow();
          a.immersive();
        });
    search.addTextChangedListener(
        new TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int old, int n) {}

          public void onTextChanged(CharSequence s, int start, int before, int n) {
            query = s.toString();
            filter();
          }

          public void afterTextChanged(Editable s) {}
        });
    a.style(tabs[0], true);
    String current = a.cfg.id[a.slot()];
    worker.execute(
        () -> {
          List<String> ids = list();
          ids.sort(
              Comparator.<String>comparingLong(i -> prefs.getLong("created." + i, 0))
                  .reversed()
                  .thenComparing(Library::title));
          ids.remove(current);
          ids.add(0, current);
          ArrayList<MediaInfo> all = new ArrayList<>();
          for (String id : ids) {
            if (Thread.currentThread().isInterrupted()) return;
            MediaInfo info = new MediaInfo(id);
            info.read(a);
            all.add(info);
          }
          a.runOnUiThread(
              () -> {
                if (dialog.isShowing()) {
                  items.addAll(all);
                  filter();
                }
              });
        });
  }

  void use(MediaInfo info) {
    dialog.dismiss();
    a.select(info.id);
  }

  void filter() {
    for (int i = 0; i < 4; i++) a.style(tabs[i], i == kind);
    shown.clear();
    for (MediaInfo m : items) if (m.matches(a, kind, query)) shown.add(m);
    count.setText(
        shown.isEmpty()
            ? a.getString(R.string.lib_empty)
            : a.getString(R.string.lib_hint, shown.size()));
    notifyDataSetChanged();
    grid.setSelection(0);
  }

  public int getCount() {
    return shown.size();
  }

  public Object getItem(int position) {
    return shown.get(position);
  }

  public long getItemId(int position) {
    return position;
  }

  // Bound thumbnail memory independently of the number of imported wallpapers.
  final android.util.LruCache<String, Bitmap> thumbnails =
      new android.util.LruCache<String, Bitmap>(10 << 20) {
        protected int sizeOf(String key, Bitmap value) {
          return value.getAllocationByteCount();
        }
      };
  final Set<String> requested = new HashSet<>();

  public View getView(int position, View old, ViewGroup parent) {
    MediaInfo m = shown.get(position);
    boolean active = m.id.equals(a.cfg.id[a.slot()]);
    int color = tints[m.type];
    LinearLayout card = a.row(false);
    card.setLayoutParams(new AbsListView.LayoutParams(-1, a.dp(105)));
    card.setGravity(Gravity.CENTER_VERTICAL);
    card.setPadding(a.dp(9), a.dp(8), a.dp(9), a.dp(8));
    GradientDrawable bg = a.shape(active ? 0xff1a3436 : 0xff1e2b3a, 13);
    if (active) bg.setStroke(a.dp(1), a.MINT);
    card.setBackground(bg);
    FrameLayout cover = new FrameLayout(a);
    cover.setClipToOutline(true);
    GradientDrawable fallback =
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            new int[] {
              0xff192440, m.type == MediaInfo.SCENE ? 0xff576acf : 0xff396170, 0xff75d9c5
            });
    fallback.setCornerRadius(a.dp(9));
    cover.setBackground(fallback);
    a.add(card, cover, 78, 86, 0, 0);
    Bitmap thumb = thumbnails.get(m.id);
    if (thumb != null) {
      ImageView im = new ImageView(a);
      im.setScaleType(ImageView.ScaleType.CENTER_CROP);
      im.setImageBitmap(thumb);
      cover.addView(im, new FrameLayout.LayoutParams(-1, -1));
    } else {
      TextView mark =
          a.text(
              m.type == MediaInfo.VIDEO ? "▶" : m.type == MediaInfo.SCENE ? "◈" : "◇",
              30,
              0xffe6f4ff,
              true);
      mark.setGravity(Gravity.CENTER);
      cover.addView(mark, new FrameLayout.LayoutParams(-1, -1));
      if (requested.add(m.id) && !worker.isShutdown()) {
        worker.execute(
            () -> {
              Bitmap received = m.thumbnail();
              a.runOnUiThread(
                  () -> {
                    if (!dialog.isShowing() || received == null) return;
                    requested.remove(m.id);
                    thumbnails.put(m.id, received);
                    int index = shown.indexOf(m);
                    if (index >= grid.getFirstVisiblePosition()
                        && index <= grid.getLastVisiblePosition()) notifyDataSetChanged();
                  });
            });
      }
    }
    LinearLayout meta = a.row(true);
    a.add(card, meta, 0, -1, 1, 10);
    LinearLayout head = a.row(false);
    a.add(meta, head, -1, 22, 0, 0);
    TextView name = a.text(m.name, 14, a.TEXT, true);
    name.setSingleLine();
    name.setEllipsize(TextUtils.TruncateAt.END);
    a.add(head, name, 0, -1, 1, 0);
    if (active) {
      int selected =
          !a.cfg.still[a.slot()].isEmpty()
              ? R.string.lib_still
              : a.cfg.lite[a.slot()] ? R.string.lib_currentcopy : R.string.lib_current;
      a.add(head, a.text(a.getString(selected), 11, a.MINT, true), -2, -1, 0, 6);
    }
    TextView source = a.text(a.getString(m.origin), 12, a.MUTED, false);
    source.setSingleLine();
    source.setEllipsize(TextUtils.TruncateAt.END);
    a.add(meta, source, -1, 19, 0, 0);
    LinearLayout labels = a.row(false);
    a.add(meta, labels, -1, 21, 0, 3);
    tag(labels, a.getString(MediaInfo.TYPES[m.type]), color);
    tag(labels, m.format, 0xffbdcde0);
    String sizes = m.size(a);
    if (m.copy > 0)
      sizes +=
          "  +  " + a.getString(R.string.lib_lite) + " " + Formatter.formatShortFileSize(a, m.copy);
    TextView size = a.text(sizes, 11, a.MUTED, false);
    size.setSingleLine();
    size.setEllipsize(TextUtils.TruncateAt.END);
    a.add(meta, size, -1, 17, 0, 2);
    return card;
  }

  void tag(LinearLayout row, String label, int color) {
    TextView badge = a.text(label, 11, color, true);
    badge.setGravity(Gravity.CENTER);
    badge.setBackground(a.shape((color & 0xffffff) | 0x19000000, 6));
    badge.setPadding(a.dp(6), 0, a.dp(6), 0);
    badge.setSingleLine();
    a.add(row, badge, -2, -1, 0, row.getChildCount() == 0 ? 0 : 5);
  }

  void property(LinearLayout table, int title, String value) {
    LinearLayout row = a.row(false);
    a.add(table, row, -1, -2, 0, 9);
    a.add(row, a.text(a.getString(title), 13, a.MUTED, false), 100, -2, 0, 0);
    TextView text = a.text(value, 13, a.TEXT, true);
    text.setGravity(Gravity.END);
    a.add(row, text, 0, -2, 1, 6);
  }

  void details(MediaInfo m) {
    LinearLayout content = a.row(true);
    content.setPadding(a.dp(17), a.dp(14), a.dp(17), a.dp(16));
    content.setBackground(a.shape(a.CARD, 20));
    LinearLayout head = a.row(false);
    a.add(content, head, -1, 39, 0, 0);
    a.add(head, a.text(a.getString(R.string.lib_more), 19, a.TEXT, true), 0, -1, 1, 0);
    Dialog panel = new Dialog(a);
    panel.requestWindowFeature(Window.FEATURE_NO_TITLE);
    a.add(head, a.button(a.getString(R.string.close), v -> panel.dismiss()), 72, 34, 0, 6);
    ScrollView scroll = new ScrollView(a);
    a.add(content, scroll, -1, 0, 1, 0);
    LinearLayout table = a.row(true);
    scroll.addView(table);
    a.add(table, a.text(m.name, 17, a.MINT, true), -1, -2, 0, 9);
    property(table, R.string.lib_origin, a.getString(m.origin));
    property(table, R.string.lib_type, a.getString(MediaInfo.TYPES[m.type]));
    property(table, R.string.lib_path, m.format);
    property(table, R.string.lib_original, m.size(a));
    if (m.copy > 0) property(table, R.string.lib_lite, Formatter.formatShortFileSize(a, m.copy));
    property(table, R.string.lib_saved, Formatter.formatShortFileSize(a, m.local));
    LinearLayout bottom = a.row(false);
    a.add(content, bottom, -1, 40, 0, 12);
    if (!m.id.equals("master") && !m.id.equals("demo")) {
      TextView remove =
          a.button(
              a.getString(R.string.remove),
              v -> {
                panel.dismiss();
                confirmRemove(m);
              });
      remove.setTextColor(0xffffaa98);
      a.add(bottom, remove, 0, -1, 1, 0);
    }
    TextView select =
        a.button(
            a.getString(R.string.lib_select),
            v -> {
              panel.dismiss();
              use(m);
            });
    a.style(select, true);
    a.add(bottom, select, 0, -1, 1.6f, bottom.getChildCount() == 0 ? 0 : 8);
    panel.setContentView(content);
    panel.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
    panel.show();
    android.graphics.Rect r = a.getWindowManager().getCurrentWindowMetrics().getBounds();
    panel
        .getWindow()
        .setLayout(
            Math.min(a.dp(428), r.width() - a.dp(24)), Math.min(a.dp(356), r.height() - a.dp(58)));
  }

  void confirmRemove(MediaInfo m) {
    VideoCopy job = VideoCopy.current;
    if (Arrays.asList(a.cfg.id).contains(m.id)
        || Arrays.asList(Config.read().id).contains(m.id)
        || (job != null && !job.done && m.id.equals(job.id))) {
      a.toast(a.getString(R.string.in_use));
      return;
    }
    new AlertDialog.Builder(a)
        .setMessage(R.string.confirm_remove)
        .setNegativeButton(R.string.cancel, null)
        .setPositiveButton(
            R.string.remove,
            (d, n) -> {
              items.remove(m);
              thumbnails.remove(m.id);
              filter();
              new Thread(() -> erase(m.id), "DuoRemove").start();
            })
        .show();
  }
}
