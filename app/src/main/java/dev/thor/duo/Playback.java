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

  // Time is monotonic except for the Android exit timestamp, which is wall time.
  static final class Memory {
    private static final long MB = 1024L * 1024;
    private static final long STABLE_MS = 15_000;
    private long healthySince = -1;
    private long retryAfter;
    private long burstStart;
    private int appearances;
    boolean holding;

    void hold(long now) {
      holding = true;
      healthySince = -1;
      retryAfter = Math.max(retryAfter, now + STABLE_MS);
    }

    void afterKill(long now, long ageMs) {
      if (ageMs >= 0 && ageMs < 90_000) {
        hold(now);
        retryAfter = now + 30_000;
      }
    }

    // A launcher restart loop can churn decoders faster than trim events arrive.
    void appeared(long now) {
      if (appearances == 0 || now - burstStart > 2500) {
        appearances = 0;
        burstStart = now;
      }
      if (++appearances >= 4) hold(now);
    }

    void sample(long now, long total, long available, long threshold, boolean low) {
      // Leave headroom for two decoders. Scale down the reserve on small devices.
      long reserve = Math.min(192 * MB, total / 24);
      long limit = Math.max(threshold + reserve, Math.min(768 * MB, total / 12));
      if (low || available <= limit) {
        hold(now);
      } else if (holding) {
        if (available < limit + Math.min(256 * MB, total / 16)) {
          healthySince = -1;
        } else if (healthySince < 0) {
          healthySince = now;
        } else if (now >= retryAfter && now - healthySince >= STABLE_MS) {
          holding = false;
        }
      }
    }

    void stopSampling() {
      healthySince = -1;
    }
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
