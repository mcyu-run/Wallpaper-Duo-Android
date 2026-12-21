#version 300 es
precision highp float;
in vec2 uv;
out vec4 colour;
uniform sampler2D bitmap;
uniform vec4 tint;
uniform vec2 uvLimit;
uniform mat3 frameUv;
uniform vec4 effect;
uniform float hologram;
void main(){
 vec2 q=uv;
 if(any(lessThan(q,vec2(0.)))||any(greaterThan(q,vec2(1.))))discard;
 q.x+=effect.y*.006*sin(q.y*15.+effect.x)*sin(3.14159*q.x);
 q.y+=effect.z*.004*cos(q.x*12.+1.27*effect.x)*sin(3.14159*q.y);
 if(hologram>.5){
    float scan=.5+.5*sin(q.y*1510.+effect.x*4.);
    q.x+=.0015*sin(q.y*220.+effect.x*5.)*scan;
    vec4 pixel=texture(bitmap,(frameUv*vec3(q*uvLimit,1.)).xy);
    float light=dot(pixel.rgb,vec3(.299,.587,.114));
    colour=vec4(tint.rgb*(.18+1.65*light),pixel.a*tint.a*(.35+.33*scan));
 }else{
    colour=texture(bitmap,(frameUv*vec3(q*uvLimit,1.)).xy)*tint;
 }
 colour.rgb*=1.+.08*effect.w*sin(effect.x*2.);
}
