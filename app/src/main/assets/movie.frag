#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;
in vec2 uv;
out vec4 colour;
uniform samplerExternalOES movie;
uniform mat4 transform;
void main(){
 if(any(lessThan(uv,vec2(0.)))||any(greaterThan(uv,vec2(1.))))discard;
 colour=texture(movie,(transform*vec4(uv.x,1.-uv.y,0.,1.)).xy);
}
