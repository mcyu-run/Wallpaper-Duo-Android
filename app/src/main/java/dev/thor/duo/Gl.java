package dev.thor.duo;

import static android.opengl.GLES30.*;

import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.util.*;

final class Gl {
  static String asset(String name) throws Exception {
    try (InputStream in = Library.app.getAssets().open(name);
        ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      byte[] b = new byte[4096];
      int n;
      while ((n = in.read(b)) > 0) out.write(b, 0, n);
      return out.toString("UTF-8");
    }
  }

  static int shader(int kind, String source) {
    int s = glCreateShader(kind);
    glShaderSource(s, source);
    glCompileShader(s);
    int[] ok = new int[1];
    glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0);
    if (ok[0] == 0) throw new IllegalStateException(glGetShaderInfoLog(s));
    return s;
  }

  static int link(String name) throws Exception {
    int
        vs =
            shader(
                GL_VERTEX_SHADER,
                asset(
                    name.equals("sprites") || name.equals("puppet")
                        ? name + ".vert"
                        : "quad.vert")),
        fs =
            shader(
                GL_FRAGMENT_SHADER, asset(name.equals("puppet") ? "layer.frag" : name + ".frag"));
    int p = glCreateProgram();
    glAttachShader(p, vs);
    glAttachShader(p, fs);
    glLinkProgram(p);
    glDeleteShader(vs);
    glDeleteShader(fs);
    int[] ok = new int[1];
    glGetProgramiv(p, GL_LINK_STATUS, ok, 0);
    if (ok[0] == 0) throw new IllegalStateException(glGetProgramInfoLog(p));
    return p;
  }

  int program;
  final Map<String, Integer> loc = new HashMap<>();
  final float[] mat = {1, 0, 0, 0, 1, 0, 0, 0, 1};

  Gl(String name) throws Exception {
    program = link(name);
  }

  int u(String name) {
    Integer n = loc.get(name);
    if (n == null) {
      n = glGetUniformLocation(program, name);
      loc.put(name, n);
    }
    return n;
  }

  void begin() {
    glUseProgram(program);
    glActiveTexture(GL_TEXTURE0);
    matrix(1, 0, 0, 1, 0, 0);
  }

  void matrix(float a, float b, float c, float d, float x, float y) {
    mat[0] = a;
    mat[1] = b;
    mat[3] = c;
    mat[4] = d;
    mat[6] = x;
    mat[7] = y;
    glUniformMatrix3fv(u("place"), 1, false, mat, 0);
  }

  static int newTex(int target, boolean repeat) {
    int[] id = new int[1];
    glGenTextures(1, id, 0);
    glBindTexture(target, id[0]);
    glTexParameteri(target, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(target, GL_TEXTURE_WRAP_S, repeat ? GL_REPEAT : GL_CLAMP_TO_EDGE);
    glTexParameteri(target, GL_TEXTURE_WRAP_T, repeat ? GL_REPEAT : GL_CLAMP_TO_EDGE);
    return id[0];
  }

  static void draw() {
    glDrawArrays(GL_TRIANGLES, 0, 3);
  }
}
