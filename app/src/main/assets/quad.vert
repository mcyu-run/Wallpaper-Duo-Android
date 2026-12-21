#version 300 es
out vec2 uv;
uniform mat3 place;
void main(){
 vec2 v=vec2((gl_VertexID << 1) & 2,gl_VertexID & 2);
 gl_Position=vec4((place*vec3(2.*v-1.,1.)).xy,0.,1.);
 uv=vec2(v.x,1.-v.y);
}
