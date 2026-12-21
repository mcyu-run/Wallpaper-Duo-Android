#version 300 es
precision highp float;
in vec2 uv;
out vec4 colour;
uniform float T;
uniform vec4 crop;
void main(){
 vec2 p=(crop.xy+vec2(uv.x-.5,.5-uv.y)*crop.zw)/700.;
 float f=.5+.5*cos(3.*p.y-1.5*p.x+sin(T));
 vec3 a=mix(vec3(.05,.1,.22),vec3(.28,.47,.96),f);
 colour=vec4(mix(a,vec3(.45,.98,.81),pow(.5+.5*cos(4.*p.y+3.*p.x+.8*sin(2.*T)),6.)*.64),1.);
}
