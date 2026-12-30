#version 300 es
precision mediump float;
in vec2 uv;
out vec4 colour;
uniform sampler2D stillFrame;
void main() {
  colour = texture(stillFrame, uv);
}
