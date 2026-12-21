package dev.thor.duo;

import static android.opengl.GLES30.*;

import java.io.IOException;
import java.nio.*;
import java.util.*;
import org.json.*;

/** Planar MDLV0019 meshes with MDLS0002 bind / default poses and MDLA0005 tracks. */
final class Puppet {
  private static final int STRIDE = 80;
  private final ByteBuffer bytes;
  private final int vertices, vertexStart;
  private final ShortBuffer indices;
  private final FloatBuffer output;
  private final float[] scratch;
  private final Bone[] bones;
  private final List<Track> tracks = new ArrayList<>();
  private long prepared = Long.MIN_VALUE;

  private static void require(boolean ok) throws IOException {
    if (!ok) throw new IOException("Unsupported puppet layout");
  }

  private static String string(ByteBuffer b) throws IOException {
    int start = b.position();
    while (b.hasRemaining() && b.position() - start < 1024) {
      if (b.get() == 0)
        return new String(
            b.array(), start, b.position() - start - 1, java.nio.charset.StandardCharsets.UTF_8);
    }
    throw new IOException("Invalid model string");
  }

  private static float finite(float v) throws IOException {
    require(Float.isFinite(v) && Math.abs(v) < 1e6f);
    return v;
  }

  // 2D affine matrix [a c x; b d y; 0 0 1], column-major in the source model.
  private static final class Matrix {
    float a, b, c, d, x, y;

    void read(ByteBuffer buf) throws IOException {
      int off = buf.position();
      a = finite(buf.getFloat(off));
      b = finite(buf.getFloat(off + 4));
      c = finite(buf.getFloat(off + 16));
      d = finite(buf.getFloat(off + 20));
      x = finite(buf.getFloat(off + 48));
      y = finite(buf.getFloat(off + 52));
      buf.position(off + 64);
    }

    void multiply(Matrix m, Matrix n) {
      float aa = m.a * n.a + m.c * n.b, bb = m.b * n.a + m.d * n.b;
      float cc = m.a * n.c + m.c * n.d, dd = m.b * n.c + m.d * n.d;
      float xx = m.a * n.x + m.c * n.y + m.x, yy = m.b * n.x + m.d * n.y + m.y;
      a = aa;
      b = bb;
      c = cc;
      d = dd;
      x = xx;
      y = yy;
    }

    void inverseOf(Matrix m) throws IOException {
      float det = m.a * m.d - m.c * m.b;
      require(Math.abs(det) > 1e-7f && Float.isFinite(det));
      a = m.d / det;
      b = -m.b / det;
      c = -m.c / det;
      d = m.a / det;
      x = -(a * m.x + c * m.y);
      y = -(b * m.x + d * m.y);
    }
  }

  private static final class Bone {
    Bone parent;
    final Matrix bind = new Matrix(),
        inverse = new Matrix(),
        rest = new Matrix(),
        world = new Matrix(),
        deform = new Matrix();
    float dx, dy, angle, scaleX, scaleY;

    void pose() {
      float cs = (float) Math.cos(angle), sn = (float) Math.sin(angle);
      world.a = (rest.a * cs - rest.b * sn) * scaleX;
      world.b = (rest.a * sn + rest.b * cs) * scaleX;
      world.c = (rest.c * cs - rest.d * sn) * scaleY;
      world.d = (rest.c * sn + rest.d * cs) * scaleY;
      world.x = rest.x + dx;
      world.y = rest.y + dy;
      if (parent != null) world.multiply(parent.world, world);
      deform.multiply(world, inverse);
    }
  }

  private static final class Track {
    int frames, start, stride;
    float speed, weight;

    float delta(ByteBuffer b, int base, int key, float mix, int field) {
      int p = base + key * 36 + field;
      float a = b.getFloat(p), z = b.getFloat(p + 36);
      float value = (a + (z - a) * mix - b.getFloat(base + field)) * weight;
      return Float.isFinite(value) && Math.abs(value) < 65536 ? value : 0;
    }

    void add(ByteBuffer buf, Bone[] bones, long ms) {
      double f = ms * .001 * speed;
      f -= Math.floor(f / frames) * frames;
      int index = Math.min(frames - 1, (int) f);
      float mix = (float) (f - index);
      for (int i = 0; i < bones.length; i++) {
        Bone bone = bones[i];
        int base = start + i * stride;
        bone.dx += delta(buf, base, index, mix, 0);
        bone.dy += delta(buf, base, index, mix, 4);
        bone.angle += delta(buf, base, index, mix, 20);
        bone.scaleX += delta(buf, base, index, mix, 24);
        bone.scaleY += delta(buf, base, index, mix, 28);
      }
    }
  }

  // The object editor assigns different layer IDs to clones even if they share
  // exactly the same tracks and rates. Reuse their skinned vertex buffer.
  static String cacheKey(String path, JSONArray settings) {
    StringBuilder key = new StringBuilder(path);
    if (settings != null)
      for (int i = 0; i < Math.min(settings.length(), 128); i++) {
        JSONObject a = settings.optJSONObject(i);
        if (a == null || !Scene.enabled(a)) continue;
        key.append('/')
            .append(a.optInt("animation", -1))
            .append(':')
            .append(Scene.vec(a, "blend", 1)[0])
            .append(':')
            .append(Scene.vec(a, "rate", 1)[0]);
      }
    return key.toString();
  }

  Puppet(byte[] data, JSONArray animation) throws IOException {
    bytes = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    ByteBuffer b = bytes;
    require("MDLV0019".equals(string(b)));
    b.getInt();
    require(b.getInt() == 1 && b.getInt() == 1);
    string(b);
    b.position(b.position() + 28);
    require(b.getInt() == 0x0180000f);
    int length = b.getInt();
    require(length > 0 && length <= STRIDE * 32768 && length % STRIDE == 0);
    vertexStart = b.position();
    vertices = length / STRIDE;
    b.position(vertexStart + length);
    int size = b.getInt();
    require(size > 0 && size <= 1024 * 1024 && size % 6 == 0 && size <= b.remaining());
    indices = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).asShortBuffer();
    for (int i = 0; i < size / 2; i++) {
      short idx = b.getShort();
      require((idx & 65535) < vertices);
      indices.put(idx);
    }
    indices.flip();
    require("MDLS0002".equals(string(b)));
    int end = b.getInt(), count = b.getInt();
    require(count >= 1 && count <= 128 && end <= data.length);
    bones = new Bone[count];
    for (int i = 0; i < count; i++) {
      Bone bone = bones[i] = new Bone();
      string(b);
      b.getInt();
      int parent = b.getInt();
      require(parent >= -1 && parent < i && b.getInt() == 64);
      bone.bind.read(b);
      string(b);
      if (parent >= 0) {
        bone.parent = bones[parent];
        bone.bind.multiply(bone.parent.bind, bone.bind);
      }
      bone.inverse.inverseOf(bone.bind);
    }
    // Independent default pose moves disjoint UV islands back onto the body.
    b.getShort();
    require(b.get() == 1 && b.position() + 64 * count <= end);
    for (Bone bone : bones) bone.rest.read(b);
    scratch = new float[vertices * 4];
    for (int i = 0; i < vertices; i++) {
      int o = vertexStart + i * STRIDE;
      finite(b.getFloat(o));
      finite(b.getFloat(o + 4));
      float total = 0;
      for (int j = 0; j < 4; j++) {
        int id = b.getInt(o + 40 + j * 4);
        float w = finite(b.getFloat(o + 56 + j * 4));
        require(w >= 0 && w <= 1.001f && (w == 0 || (id >= 0 && id < count)));
        total += w;
      }
      require(Math.abs(total - 1) < .02f);
      scratch[4 * i + 2] = finite(b.getFloat(o + 72));
      scratch[4 * i + 3] = finite(b.getFloat(o + 76));
    }
    output =
        ByteBuffer.allocateDirect(vertices * 16).order(ByteOrder.nativeOrder()).asFloatBuffer();
    if (animation != null && end < data.length) {
      b.position(end);
      try {
        readTracks(b, animation);
      } catch (IOException | IllegalArgumentException | BufferUnderflowException ex) {
        // A newer animation block can still use the complete rest pose.
        tracks.clear();
      }
    }
    android.util.Log.i(
        "Duo",
        "Puppet vertices=" + vertices + " bones=" + bones.length + " tracks=" + tracks.size());
  }

  private void readTracks(ByteBuffer b, JSONArray settings) throws IOException {
    require("MDLA0005".equals(string(b)));
    int end = b.getInt(), count = b.getInt();
    require(end <= b.limit() && count >= 0 && count <= 128);
    Map<Integer, JSONObject> enabled = new HashMap<>();
    for (int i = 0; i < Math.min(settings.length(), 128); i++) {
      JSONObject a = settings.optJSONObject(i);
      if (a != null && Scene.enabled(a)) enabled.put(a.optInt("animation", -1), a);
    }
    for (int n = 0; n < count; n++) {
      int id = b.getInt();
      b.getInt();
      string(b);
      String mode = string(b);
      float fps = finite(b.getFloat());
      int frames = b.getInt();
      b.getInt();
      require(frames > 0 && frames <= 12000 && b.getInt() == bones.length);
      int stride = 8 + (frames + 1) * 36;
      int start = b.position() + 8;
      require(b.position() + (long) stride * bones.length <= end);
      for (int j = 0; j < bones.length; j++) {
        b.getInt();
        require(b.getInt() == stride - 8);
        b.position(b.position() + stride - 8);
      }
      JSONObject a = enabled.get(id);
      if (a != null && "loop".equals(mode)) {
        Track t = new Track();
        t.stride = stride;
        t.start = start;
        t.frames = frames;
        t.weight = SceneEffects.clamp(Scene.vec(a, "blend", 1)[0], 0, 1);
        t.speed = SceneEffects.clamp(Scene.vec(a, "rate", 1)[0] * fps, -600, 600);
        tracks.add(t);
      }
      if (n + 1 < count) b.position(b.position() + 34);
    }
  }

  private void prepare(long time) {
    if (prepared == time) return;
    for (Bone bone : bones) {
      bone.dx = bone.dy = bone.angle = 0;
      bone.scaleX = bone.scaleY = 1;
    }
    for (Track t : tracks) t.add(bytes, bones, time);
    for (Bone bone : bones) bone.pose();
    for (int i = 0; i < vertices; i++) {
      int o = vertexStart + i * STRIDE;
      float x = bytes.getFloat(o), y = bytes.getFloat(o + 4), px = 0, py = 0;
      for (int j = 0; j < 4; j++) {
        float weight = bytes.getFloat(o + 56 + j * 4);
        if (weight == 0) continue;
        Matrix m = bones[bytes.getInt(o + 40 + j * 4)].deform;
        px += weight * (m.a * x + m.c * y + m.x);
        py += weight * (m.b * x + m.d * y + m.y);
      }
      scratch[i * 4] = px;
      scratch[i * 4 + 1] = py;
    }
    output.clear();
    output.put(scratch);
    output.flip();
    prepared = time;
  }

  void draw(Gl g, long time, float width, float height) {
    prepare(time);
    glUniform2f(g.u("toUnit"), 2f / width, 2f / height);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 4, GL_FLOAT, false, 16, output);
    glDrawElements(GL_TRIANGLES, indices.limit(), GL_UNSIGNED_SHORT, indices);
    glDisableVertexAttribArray(0);
  }
}
