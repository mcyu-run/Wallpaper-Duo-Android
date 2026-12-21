#version 300 es
layout(location=0) in vec4 vertex;
uniform mat3 place;
uniform vec2 toUnit;
out vec2 uv;
void main() {
    gl_Position = vec4((place * vec3(vertex.xy * toUnit, 1.)).xy, 0., 1.);
    uv = vertex.zw;
}
