package dev.thor.duo;

import android.graphics.SurfaceTexture;
import android.view.*;

final class Monitor extends ViewGroup {
  final MainActivity activity;
  final android.graphics.Paint edge = new android.graphics.Paint();
  final Hub.Panel[] panels = new Hub.Panel[2];

  Monitor(MainActivity a) {
    super(a);
    activity = a;
    edge.setColor(0xaa0b1118);
    edge.setStrokeWidth(Math.max(1, a.dp(1)));
    setClipChildren(true);
    for (int n = 0; n < 2; n++) {
      final boolean bottom = n == 1;
      final Hub.Panel p =
          new Hub.Panel(
              bottom,
              true,
              (id, s, ok, entries, w, h) ->
                  a.runOnUiThread(() -> a.report(id, s, ok, entries, w, h)));
      panels[n] = p;
      TextureView v = new TextureView(a);
      v.setOpaque(true);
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
      v.setContentDescription(
          bottom
              ? a.getString(R.string.bottom_description)
              : a.getString(R.string.top_description));
      v.setOnTouchListener(new Drag(a, bottom));
      addView(v);
    }
  }

  void visibility(boolean show) {
    for (Hub.Panel p : panels) Hub.instance.visible(p, show && (!single || !p.lower));
  }

  PanelLayout layout;
  int space;
  boolean single;

  void mode(boolean active, PanelLayout pair, boolean singlePanel) {
    if (single != singlePanel) {
      single = singlePanel;
      getChildAt(1).setVisibility(single ? View.GONE : View.VISIBLE);
      Hub.instance.visible(panels[1], !single);
    }
    layout =
        active
            ? pair
            : new PanelLayout(pair.main, pair.secondary, pair.horizontal, pair.reverse, 5);
    requestLayout();
  }

  protected void onMeasure(int w, int h) {
    int width = MeasureSpec.getSize(w), height = MeasureSpec.getSize(h);
    setMeasuredDimension(width, height);
    if (layout == null) return;
    float scale =
        single
            ? Math.min(width / layout.main.mmW, height / layout.main.mmH)
            : Math.min(width / layout.width, height / layout.height);
    space = Math.round(layout.gap * scale);
    for (int i = 0; i < (single ? 1 : 2); i++) {
      PanelLayout.Panel panel = layout.panel(i == 1);
      int x = Math.max(1, Math.round(panel.mmW * scale)),
          y = Math.max(1, Math.round(panel.mmH * scale));
      getChildAt(i)
          .measure(
              MeasureSpec.makeMeasureSpec(x, MeasureSpec.EXACTLY),
              MeasureSpec.makeMeasureSpec(y, MeasureSpec.EXACTLY));
    }
  }

  protected void onLayout(boolean changed, int x, int y, int right, int bottom) {
    if (layout == null) return;
    if (single) {
      View main = getChildAt(0);
      int w = main.getMeasuredWidth(), h = main.getMeasuredHeight();
      int left = (getWidth() - w) / 2, top = (getHeight() - h) / 2;
      main.layout(left, top, left + w, top + h);
      return;
    }
    boolean horizontal = layout.horizontal;
    int cursor =
        (horizontal
            ? getWidth() - getChildAt(0).getMeasuredWidth() - getChildAt(1).getMeasuredWidth()
            : getHeight() - getChildAt(0).getMeasuredHeight() - getChildAt(1).getMeasuredHeight());
    cursor = (cursor - space) / 2;
    for (int i = 0; i < 2; i++) {
      View view = getChildAt(layout.reverse ? 1 - i : i);
      int vw = view.getMeasuredWidth(), vh = view.getMeasuredHeight();
      int left = horizontal ? cursor : (getWidth() - vw) / 2,
          top = horizontal ? (getHeight() - vh) / 2 : cursor;
      view.layout(left, top, left + vw, top + vh);
      cursor += (horizontal ? vw : vh) + space;
    }
  }

  // A preview seam identifies the two touch targets even with no physical gap.
  @Override
  protected void dispatchDraw(android.graphics.Canvas c) {
    super.dispatchDraw(c);
    if (single || layout == null || space > 0) return;
    View first = getChildAt(layout.reverse ? 1 : 0);
    if (layout.horizontal) c.drawLine(first.getRight(), 0, first.getRight(), getHeight(), edge);
    else c.drawLine(0, first.getBottom(), getWidth(), first.getBottom(), edge);
  }

  static final class Drag extends ScaleGestureDetector.SimpleOnScaleGestureListener
      implements OnTouchListener {
    final MainActivity a;
    final boolean bottom;
    final ScaleGestureDetector scale;
    float x, y, zoom, px, py;
    int slot;

    Drag(MainActivity a, boolean b) {
      this.a = a;
      bottom = b;
      scale = new ScaleGestureDetector(a, this);
    }

    public boolean onScale(ScaleGestureDetector d) {
      zoom = Math.max(PanelLayout.fine(slot) ? 50 : 100, Math.min(260, zoom * d.getScaleFactor()));
      a.cfg.zoom[slot] = Math.round(zoom);
      a.updateCrop();
      x = a.cfg.x[slot];
      y = a.cfg.y[slot];
      return true;
    }

    public boolean onTouch(View v, MotionEvent e) {
      int action = e.getActionMasked();
      if (e.getPointerCount() == 0) return false;
      if (action == MotionEvent.ACTION_DOWN) {
        a.target = bottom ? 2 : 1;
        if (a.cfg.linked && a.crop != 0) a.crop = bottom ? 4 : 3;
        slot = a.editSlot();
        a.sync();
        x = a.cfg.x[slot];
        y = a.cfg.y[slot];
        zoom = a.cfg.zoom[slot];
      }
      scale.onTouchEvent(e);
      if (action == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1 && !scale.isInProgress()) {
        Hub.Panel p = a.monitor.panels[bottom ? 1 : 0];
        x = a.panLimits.x.clamp(x - (e.getX() - px) / v.getWidth() * 2048 * p.spanX);
        y = a.panLimits.y.clamp(y + (e.getY() - py) / v.getHeight() * 2048 * p.spanY);
        if ((a.panLimits.x.movable || a.panLimits.y.movable)
            && (a.cfg.x[slot] != Math.round(x) || a.cfg.y[slot] != Math.round(y))) {
          a.cfg.x[slot] = Math.round(x);
          a.cfg.y[slot] = Math.round(y);
          a.updateCrop();
        }
      }
      int index = action == MotionEvent.ACTION_POINTER_UP && e.getActionIndex() == 0 ? 1 : 0;
      px = e.getX(index);
      py = e.getY(index);
      return true;
    }
  }
}
