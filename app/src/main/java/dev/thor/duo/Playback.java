package dev.thor.duo;

final class Playback {
  static final int[] MODES = {60, 30, 15};
  static final int[] TIMEOUTS = {0, 15, 30, 60, 120, 300, 600};

  static int timeoutFor(int fps) {
    return fps == 60 ? 0 : fps == 15 ? 30 : 60;
  }

  static int rate(int fps, int seconds, long elapsed, boolean editing, boolean animated) {
    if (!animated) return 0;
    if (!editing && seconds > 0 && elapsed >= seconds * 1000L) return Math.min(10, fps);
    return fps;
  }

  static boolean allowed(boolean visible, boolean displayOn, boolean surface) {
    return visible && displayOn && surface;
  }

  static int[] fit(int w, int h, int limit) {
    if (w <= 0 || h <= 0 || limit < 2) throw new IllegalArgumentException();
    double scale = Math.min(1.0, (double) limit / Math.max(w, h));
    return new int[] {
      Math.max(2, (int) Math.round(w * scale / 2) * 2),
      Math.max(2, (int) Math.round(h * scale / 2) * 2)
    };
  }
}
