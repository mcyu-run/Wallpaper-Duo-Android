package dev.thor.duo;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.ComponentCallbacks2;
import android.content.Context;
import android.content.res.Configuration;
import android.os.SystemClock;
import android.util.Log;
import java.util.List;

/** State changes and scene disposal are serialized with drawing on DuoGL. */
final class MemoryWatch implements ComponentCallbacks2 {
  private final Hub hub;
  private final ActivityManager manager;
  private final ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
  private final Playback.Memory memory = new Playback.Memory();
  private boolean checkedExit;
  private boolean watching;
  private boolean liveVisible;
  private final Runnable poll = this::sample;

  MemoryWatch(Hub hub, Context app) {
    this.hub = hub;
    manager = app.getSystemService(ActivityManager.class);
    app.registerComponentCallbacks(this);
  }

  boolean holding() {
    return memory.holding;
  }

  void visible(boolean any, boolean live) {
    if (live && !liveVisible) {
      boolean wasHolding = holding();
      memory.appeared(SystemClock.elapsedRealtime());
      if (!wasHolding && holding()) Log.i("Duo", "Rapid wallpaper restarts: holding frame");
    }
    liveVisible = live;
    if (watching == any) return;
    watching = any;
    if (any) {
      if (!checkedExit) {
        checkedExit = true;
        try {
          List<ApplicationExitInfo> exits = manager.getHistoricalProcessExitReasons(null, 0, 1);
          if (!exits.isEmpty()
              && exits.get(0).getReason() == ApplicationExitInfo.REASON_LOW_MEMORY) {
            memory.afterKill(
                SystemClock.elapsedRealtime(),
                System.currentTimeMillis() - exits.get(0).getTimestamp());
            if (holding()) Log.i("Duo", "Starting with a still after low-memory exit");
          }
        } catch (RuntimeException failure) {
          Log.w("Duo", "Exit history unavailable", failure);
        }
      }
      sample();
    } else {
      hub.h.removeCallbacks(poll);
      memory.stopSampling();
    }
  }

  private void sample() {
    if (!watching) return;
    boolean wasHolding = holding();
    long now = SystemClock.elapsedRealtime();
    try {
      manager.getMemoryInfo(info);
      memory.sample(now, info.totalMem, info.availMem, info.threshold, info.lowMemory);
    } catch (RuntimeException failure) {
      // A missing sample is not evidence of recovery.
      memory.stopSampling();
    }
    if (wasHolding != holding()) {
      Log.i("Duo", holding() ? "Low memory: holding frame" : "Memory stable: resuming");
      hub.wake();
    }
    hub.h.postDelayed(poll, 4000);
  }

  void protect() {
    boolean first = !holding();
    memory.hold(SystemClock.elapsedRealtime());
    if (first) {
      Log.i("Duo", "Memory pressure: holding frame");
      hub.wake();
    }
  }

  @Override
  public void onTrimMemory(int level) {
    // UI_HIDDEN is a normal transition when going home to the wallpaper.
    if (level >= TRIM_MEMORY_RUNNING_LOW && level < TRIM_MEMORY_UI_HIDDEN) onLowMemory();
  }

  @Override
  public void onLowMemory() {
    hub.h.postAtFrontOfQueue(this::protect);
  }

  @Override
  public void onConfigurationChanged(Configuration config) {}
}
