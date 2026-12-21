package dev.thor.duo;

import static android.opengl.EGL14.*;
import static android.opengl.GLES30.*;
import static dev.thor.duo.Library.*;

import android.content.res.AssetFileDescriptor;
import android.graphics.SurfaceTexture;
import android.media.*;
import android.opengl.*;
import android.os.*;
import android.view.Surface;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.concurrent.*;

/** Local, opt-in, silent H.264 proxy. Never modifies the original or the active selection. */
final class VideoCopy {
  static File file(String id) {
    return new File(dir(id), "small.mp4");
  }

  static boolean video(String id) {
    File d = dir(id);
    return id.equals("master")
        || new File(d, "movie.mp4").isFile()
        || new File(d, "movie.range").isFile();
  }

  interface Input {
    void set(FileDescriptor fd, long offset, long size) throws Exception;
  }

  static void open(String id, Input reader) throws Exception {
    if (id.equals("master")) {
      try (AssetFileDescriptor fd = app.getAssets().openFd("master.mp4")) {
        reader.set(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength());
      }
      return;
    }
    File d = dir(id), bounds = new File(d, "movie.range");
    boolean mobile = bounds.isFile();
    File f = new File(d, mobile ? "mobile.mpkg" : "movie.mp4");
    try (FileInputStream in = new FileInputStream(f)) {
      if (mobile) {
        try (DataInputStream data = new DataInputStream(new FileInputStream(bounds))) {
          reader.set(in.getFD(), data.readLong(), data.readLong());
        }
      } else reader.set(in.getFD(), 0, f.length());
    }
  }

  static volatile VideoCopy current;
  final String id;
  final int limit;
  volatile int progress;
  volatile boolean canceled, done;
  volatile int message = R.string.copy_ready;

  static synchronized VideoCopy start(String id, int limit) {
    if (current != null && !current.done) return current;
    VideoCopy job = new VideoCopy(id, limit);
    current = job;
    new Thread(job::run, "DuoVideoCopy").start();
    return job;
  }

  VideoCopy(String id, int limit) {
    this.id = id;
    this.limit = limit;
  }

  private void run() {
    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
    File target = file(id), part = new File(dir(id), "video.partial");
    try {
      if (!dir(id).isDirectory() && !dir(id).mkdirs()) throw new IOException();
      try (Pipeline pipe = new Pipeline()) {
        pipe.convert(part);
      }
      if (canceled) throw new InterruptedException();
      try (MediaMetadataRetriever probe = new MediaMetadataRetriever()) {
        probe.setDataSource(part.getPath());
        if (probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) == null
            || Long.parseLong(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))
                <= 0) throw new IOException();
      }
      if (canceled) throw new InterruptedException();
      if (!part.renameTo(target)) throw new IOException();
      progress = 100;
    } catch (InterruptedException e) {
      message = R.string.copy_canceled;
    } catch (Exception | OutOfMemoryError e) {
      if (message == R.string.copy_ready) message = R.string.copy_failed;
      android.util.Log.w("Duo", "Video copy failed", e);
    } finally {
      part.delete();
      done = true;
    }
  }

  final class Pipeline implements AutoCloseable {
    MediaExtractor extractor = new MediaExtractor();
    MediaCodec decoder, encoder;
    MediaMuxer muxer;
    boolean started;
    int track = -1;
    Surface input, output;
    SurfaceTexture texture;
    EGLDisplay display = EGL_NO_DISPLAY;
    EGLContext context = EGL_NO_CONTEXT;
    EGLSurface egl = EGL_NO_SURFACE;
    Gl shader;
    Semaphore available = new Semaphore(0);
    float[] matrix = new float[16];
    final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

    void initGL(int w, int h) throws Exception {
      display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
      int[] v = new int[2];
      EGLConfig[] cfg = new EGLConfig[1];
      if (!eglInitialize(display, v, 0, v, 1)
          || !eglChooseConfig(
              display,
              new int[] {
                EGL_RENDERABLE_TYPE,
                0x40,
                EGL_SURFACE_TYPE,
                EGL_WINDOW_BIT,
                EGL_RED_SIZE,
                8,
                EGL_GREEN_SIZE,
                8,
                EGL_BLUE_SIZE,
                8,
                0x3142,
                1,
                EGL_NONE
              },
              0,
              cfg,
              0,
              1,
              v,
              0)
          || v[0] == 0) throw new IOException("EGL config");
      context =
          eglCreateContext(
              display,
              cfg[0],
              EGL_NO_CONTEXT,
              new int[] {EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE},
              0);
      egl = eglCreateWindowSurface(display, cfg[0], input, new int[] {EGL_NONE}, 0);
      if (!eglMakeCurrent(display, egl, egl, context)) throw new IOException("EGL surface");
      int ext = Gl.newTex(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, false);
      texture = new SurfaceTexture(ext);
      texture.setOnFrameAvailableListener(
          t -> available.release(), new Handler(Looper.getMainLooper()));
      output = new Surface(texture);
      shader = new Gl("movie");
      glViewport(0, 0, w, h);
    }

    void draw(long us) throws Exception {
      if (!available.tryAcquire(4, TimeUnit.SECONDS)) throw new IOException("Frame timeout");
      texture.updateTexImage();
      texture.getTransformMatrix(matrix);
      shader.begin();
      glUniformMatrix4fv(shader.u("transform"), 1, false, matrix, 0);
      Gl.draw();
      if (!EGLExt.eglPresentationTimeANDROID(display, egl, us * 1000L)
          || !eglSwapBuffers(display, egl)) throw new IOException("EGL encode");
    }

    boolean drain(boolean wait) throws Exception {
      for (; ; ) {
        int index = encoder.dequeueOutputBuffer(info, wait ? 10000 : 0);
        if (index == MediaCodec.INFO_TRY_AGAIN_LATER) return false;
        if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          track = muxer.addTrack(encoder.getOutputFormat());
          muxer.start();
          started = true;
        } else if (index >= 0) {
          if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
            ByteBuffer frame = encoder.getOutputBuffer(index);
            frame.position(info.offset);
            frame.limit(info.offset + info.size);
            muxer.writeSampleData(track, frame, info);
          }
          boolean end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
          encoder.releaseOutputBuffer(index, false);
          if (end) return true;
        }
      }
    }

    void convert(File tmp) throws Exception {
      open(id, extractor::setDataSource);
      MediaFormat in = null;
      for (int k = 0; k < extractor.getTrackCount(); k++) {
        MediaFormat test = extractor.getTrackFormat(k);
        if (test.getString(MediaFormat.KEY_MIME).startsWith("video/")) {
          in = test;
          extractor.selectTrack(k);
          break;
        }
      }
      if (in == null) throw new IOException("No video");
      int width = in.getInteger(MediaFormat.KEY_WIDTH),
          height = in.getInteger(MediaFormat.KEY_HEIGHT);
      if (Math.max(width, height) <= limit) {
        message = R.string.copy_small;
        throw new IOException("Already small");
      }
      int[] fit = Playback.fit(width, height, limit);
      int w = fit[0], h = fit[1], bitrate = Math.max(600000, Math.min(6500000, w * h * 3));
      long duration = in.getLong(MediaFormat.KEY_DURATION, 0);
      if (tmp.getParentFile().getUsableSpace()
          < (64L << 20) + (long) (duration / 8000000.0 * bitrate * 1.3)) {
        message = R.string.copy_space;
        throw new IOException("Insufficient space");
      }
      int rotation = in.getInteger(MediaFormat.KEY_ROTATION, 0);
      in.setInteger(MediaFormat.KEY_ROTATION, 0);
      int fps = 30;
      if (in.containsKey(MediaFormat.KEY_FRAME_RATE)) {
        Number rate = in.getNumber(MediaFormat.KEY_FRAME_RATE);
        if (rate != null) fps = Math.min(30, Math.max(1, Math.round(rate.floatValue())));
      }
      MediaFormat fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h);
      fmt.setInteger(
          MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
      fmt.setInteger(MediaFormat.KEY_BIT_RATE, bitrate);
      fmt.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
      fmt.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
      encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
      encoder.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
      input = encoder.createInputSurface();
      encoder.start();
      initGL(w, h);
      decoder = MediaCodec.createDecoderByType(in.getString(MediaFormat.KEY_MIME));
      decoder.configure(in, output, null, 0);
      decoder.start();
      muxer = new MediaMuxer(tmp.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
      if (rotation != 0) muxer.setOrientationHint(rotation);
      MediaCodec.BufferInfo decoded = new MediaCodec.BufferInfo();
      boolean fed = false, decodedEnd = false;
      long start = -1, last = -1, lastWork = SystemClock.elapsedRealtime();
      while (!canceled) {
        if (drain(decodedEnd)) break;
        if (SystemClock.elapsedRealtime() - lastWork > 15000)
          throw new IOException("Codec timeout");
        if (decodedEnd) continue;
        if (!fed) {
          int n = decoder.dequeueInputBuffer(2500);
          if (n >= 0) {
            int size = extractor.readSampleData(decoder.getInputBuffer(n), 0);
            if (size < 0) {
              fed = true;
              decoder.queueInputBuffer(n, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            } else {
              decoder.queueInputBuffer(n, 0, size, extractor.getSampleTime(), 0);
              extractor.advance();
            }
          }
        }
        int n = decoder.dequeueOutputBuffer(decoded, 5000);
        if (n < 0) continue;
        lastWork = SystemClock.elapsedRealtime();
        long pts = decoded.presentationTimeUs;
        boolean render = decoded.size > 0 && (last < 0 || pts - last >= 32000);
        decoder.releaseOutputBuffer(n, render);
        if (render) {
          if (start < 0) start = pts;
          draw(pts - start);
          last = pts;
          if (duration > 0)
            progress = (int) Math.max(0, Math.min(99, (pts - start) * 100 / duration));
        }
        if ((decoded.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
          decodedEnd = true;
          encoder.signalEndOfInputStream();
        }
      }
      if (canceled) throw new InterruptedException();
      if (!started || start < 0 || (duration > 2000000 && last - start < duration * 0.92))
        throw new IOException("Incomplete output");
      muxer.stop();
      started = false;
    }

    public void close() {
      try {
        extractor.release();
      } catch (Exception ignored) {
      }
      if (decoder != null)
        try {
          decoder.release();
        } catch (Exception ignored) {
        }
      if (output != null) output.release();
      if (texture != null) texture.release();
      if (display != EGL_NO_DISPLAY) {
        eglMakeCurrent(display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (egl != EGL_NO_SURFACE) eglDestroySurface(display, egl);
        if (context != EGL_NO_CONTEXT) eglDestroyContext(display, context);
        eglReleaseThread();
      }
      if (input != null) input.release();
      if (encoder != null)
        try {
          encoder.release();
        } catch (Exception ignored) {
        }
      if (muxer != null)
        try {
          muxer.release();
        } catch (Exception ignored) {
        }
    }
  }
}
