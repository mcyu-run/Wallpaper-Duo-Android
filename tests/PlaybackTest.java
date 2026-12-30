package dev.thor.duo;

import java.util.Arrays;

public class PlaybackTest {
  private static void check(boolean ok, String label) {
    if (!ok) throw new AssertionError(label);
  }

  public static void main(String[] args) {
    memoryPressure();
    for (int states = 0; states < 8; states++) {
      check(
          Playback.allowed((states & 1) != 0, (states & 2) != 0, (states & 4) != 0)
              == (states == 7),
          "visibility " + states);
    }
    for (int mode : Playback.MODES) {
      check(Playback.timeoutFor(mode) == (mode == 60 ? 0 : mode == 30 ? 60 : 30), "preset");
      for (int seconds : Playback.TIMEOUTS) {
        long at = seconds * 1000L;
        if (seconds > 0)
          check(Playback.rate(mode, seconds, at - 1, false, true) == mode, "before timeout");
        check(
            Playback.rate(mode, seconds, at, false, true) == (seconds == 0 ? mode : 10), "timeout");
        check(
            Playback.rate(mode, seconds, at + 86400000L, false, true) == (seconds == 0 ? mode : 10),
            "long idle");
        check(Playback.rate(mode, seconds, 0, false, true) == mode, "interaction");
        check(Playback.rate(mode, seconds, at + 1, true, true) == mode, "preview");
        check(Playback.rate(mode, seconds, at, false, false) == 0, "still on desktop");
        check(Playback.rate(mode, seconds, at, true, false) == 0, "still preview");
      }
    }
    check(Arrays.equals(Playback.fit(1920, 1080, 1280), new int[] {1280, 720}), "landscape");
    check(Arrays.equals(Playback.fit(1080, 1920, 1280), new int[] {720, 1280}), "portrait");
    check(Arrays.equals(Playback.fit(640, 480, 1280), new int[] {640, 480}), "no enlargement");
    for (int limit : new int[] {640, 960, 1280, 1920, 2304}) {
      int[] fit = Playback.fit(3840, 1619, limit);
      check(
          fit[0] == limit && fit[1] % 2 == 0 && Math.abs(fit[1] - limit * 1619.0 / 3840) <= 1,
          "aspect ratio");
    }
    try {
      Playback.fit(0, 10, 640);
      throw new AssertionError("invalid input");
    } catch (IllegalArgumentException expected) {
    }
  }

  private static void memoryPressure() {
    final long mb = 1024L * 1024;
    Playback.Memory guard = new Playback.Memory();
    guard.afterKill(0, -1);
    guard.afterKill(0, 90_000);
    check(!guard.holding, "ignore stale exits or clock changes");
    guard.sample(0, 16_000 * mb, 750 * mb, 300 * mb, false);
    check(guard.holding, "leave headroom for decoders");
    guard.sample(1_000, 16_000 * mb, 2_000 * mb, 300 * mb, false);
    guard.sample(14_000, 16_000 * mb, 900 * mb, 300 * mb, false);
    guard.sample(17_000, 16_000 * mb, 2_000 * mb, 300 * mb, false);
    check(guard.holding, "bouncing memory resets stable window");
    guard.sample(32_000, 16_000 * mb, 2_000 * mb, 300 * mb, false);
    check(!guard.holding, "stable memory resumes playback");
    guard.afterKill(33_000, 5_000);
    guard.sample(33_000, 2_048 * mb, 800 * mb, 150 * mb, false);
    guard.sample(49_000, 2_048 * mb, 800 * mb, 150 * mb, false);
    check(guard.holding, "avoid decoder restart after low-memory exit");
    guard.stopSampling();
    guard.sample(70_000, 2_048 * mb, 800 * mb, 150 * mb, false);
    check(guard.holding, "screen off is not evidence of recovery");
    guard.sample(85_000, 2_048 * mb, 800 * mb, 150 * mb, false);
    check(!guard.holding, "recover on a smaller device");
    guard.sample(86_000, 2_048 * mb, 800 * mb, 150 * mb, true);
    check(guard.holding, "always respect Android low memory");
    Playback.Memory churn = new Playback.Memory();
    for (int i = 0; i < 6; i++) churn.appeared(i * 3000L);
    check(!churn.holding, "ordinary home screen visits");
    churn.appeared(15_180);
    churn.appeared(15_380);
    churn.appeared(15_550);
    check(churn.holding, "repeated launcher restarts stop decoder churn");
  }
}
