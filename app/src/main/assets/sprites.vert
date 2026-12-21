#version 300 es
precision highp float;
uniform mat3 place;
uniform vec2 extent;
uniform vec2 center;
uniform vec4 style;
uniform vec4 motion;
out vec2 local;
out float fade;

float rand(float x) {
    uint u = uint(x);
    u ^= (u >> 16);
    u *= 0x7feb352du;
    u ^= (u >> 15);
    u *= 0x846ca68bu;
    u ^= (u >> 16);
    return float(u & 0x00ffffffu) / 16777216.;
}

void main() {
    vec2 v = 2.*vec2(gl_VertexID & 1, (gl_VertexID >> 1) & 1) - 1.;
    local = v;
    fade = 1.;
    if (style.x == 5.) {
        gl_Position = vec4((place * vec3(v,1.)).xy,0.,1.);
        return;
    }
    float key = style.w * 257. + float(gl_InstanceID)*17.;
    float t = style.y / style.z + rand(key+1.);
    float f = fract(t);
    float age = f * style.z;
    float k = key + mod(floor(t),65536.)*73.;
    float a = rand(k+2.);
    float b = rand(k+3.);
    vec2 pos = center + extent*(2.*vec2(a,b)-1.) + motion.xy*age*(.65+.7*rand(k+4.));
    float radius = motion.z * (.25+.5*rand(k+5.));
    fade = smoothstep(0.,.16,f)*(1.-smoothstep(.72,1.,f));
    if (style.x == 1.) {
        fade *= .68+.32*sin(age*3.+a*16.);
    } else if (style.x == 2.) {
        pos.x += sin(age*1.7+b*6.)*65.;
        float angle = a*6.28+age*(1.+b);
        v *= vec2(.35+.35*abs(cos(age*2.+a)),1.);
        v = mat2(cos(angle),sin(angle),-sin(angle),cos(angle))*v;
    } else if (style.x == 3.) {
        pos.x += 75.*sin(b*6.+age*1.3);
        v *= vec2(.25,.75);
    }
    gl_Position = vec4((place * vec3(pos+radius*v,1.)).xy,0.,1.);
}
