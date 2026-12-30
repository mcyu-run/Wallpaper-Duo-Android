package dev.thor.duo;

import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.service.wallpaper.WallpaperService;
import android.util.Log;
import android.view.*;

public class DuoService extends WallpaperService {
  public Engine onCreateEngine() {
    Library.init(this);
    return new DisplayEngine();
  }

  final class DisplayEngine extends Engine implements DisplayManager.DisplayListener {
    Hub.Panel panel;
    DisplayManager displays;
    boolean shown, attached, rendering;

    @Override
    public void onCreate(SurfaceHolder h) {
      super.onCreate(h);
      Display display = getDisplayContext().getDisplay();
      if (display == null) return;
      int id = display.getDisplayId();
      panel = new Hub.Panel(id != Display.DEFAULT_DISPLAY, false, null);
      panel.displayId = id;
      panel.visible = false;
      panel.picker = isPreview();
      displays = getSystemService(DisplayManager.class);
      displays.registerDisplayListener(this, null);
      setTouchEventsEnabled(true);
      setOffsetNotificationsEnabled(false);
    }

    private void refresh(boolean redraw) {
      if (panel == null) return;
      Display d = displays.getDisplay(panel.displayId);
      boolean on =
          d != null
              && d.isValid()
              && (d.getState() == Display.STATE_ON || d.getState() == Display.STATE_UNKNOWN);
      boolean next = Playback.allowed(shown, on, attached);
      if (next != rendering || (redraw && next)) {
        if (next) Screens.refresh();
        if (rendering != next)
          Log.i(
              "Duo", "display=" + panel.displayId + " visible=" + next + " picker=" + panel.picker);
        rendering = next;
        Hub.instance.visible(panel, next);
      }
    }

    @Override
    public void onDisplayChanged(int id) {
      if (panel != null && panel.displayId == id) refresh(false);
    }

    @Override
    public void onDisplayAdded(int id) {
      onDisplayChanged(id);
    }

    @Override
    public void onDisplayRemoved(int id) {
      onDisplayChanged(id);
    }

    @Override
    public void onSurfaceCreated(SurfaceHolder h) {
      super.onSurfaceCreated(h);
      if (panel == null) return;
      attached = true;
      Hub.instance.attach(panel, h.getSurface(), false);
      refresh(true);
    }

    @Override
    public void onSurfaceChanged(SurfaceHolder h, int fmt, int w, int height) {
      super.onSurfaceChanged(h, fmt, w, height);
      refresh(true);
    }

    @Override
    public void onSurfaceRedrawNeeded(SurfaceHolder h) {
      super.onSurfaceRedrawNeeded(h);
      refresh(true);
    }

    @Override
    public void onVisibilityChanged(boolean visible) {
      shown = visible;
      refresh(false);
    }

    @Override
    public void onTouchEvent(MotionEvent event) {
      if (rendering && !panel.picker) Hub.instance.interaction();
    }

    @Override
    public Bundle onCommand(
        String action, int x, int y, int z, Bundle extras, boolean resultRequested) {
      if (rendering
          && !panel.picker
          && action != null
          && (action.endsWith("tap") || action.endsWith("drop"))) Hub.instance.interaction();
      return super.onCommand(action, x, y, z, extras, resultRequested);
    }

    @Override
    public void onSurfaceDestroyed(SurfaceHolder h) {
      attached = false;
      refresh(false);
      if (panel != null) Hub.instance.detach(panel, null);
      super.onSurfaceDestroyed(h);
    }

    @Override
    public void onDestroy() {
      rendering = false;
      if (displays != null) displays.unregisterDisplayListener(this);
      if (panel != null) Hub.instance.detach(panel, null);
      panel = null;
      super.onDestroy();
    }
  }
}
