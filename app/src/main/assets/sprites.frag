#version 300 es
precision highp float;
in vec2 local;
in float fade;
uniform vec4 tint;
uniform vec4 style;
uniform vec4 motion;
out vec4 colour;
void main() {
    float r = length(local);
    float alpha;
    if (style.x == 5.) {
        float angle = atan(local.y,local.x);
        float d = abs(r-motion.w);
        float core = 1.-smoothstep(.0015,.0025+min(fwidth(r),.01),d);
        float light = .5+.5*cos(angle*6.+style.y*.7);
        alpha = core + .36*exp(-120.*d) + .12*exp(-28.*d)*light;
    } else if (style.x == 4.) {
        alpha = .32 * (1.-smoothstep(.0,1.,r));
    } else if (style.x == 2.) {
        float shape = length(vec2(local.x+.18*local.y*local.y,local.y));
        alpha = (1.-smoothstep(.76,.97,shape))*(.72+.24*local.x);
    } else {
        alpha = exp(-22.*r*r)+.20*exp(-5.*r*r);
    }
    colour = vec4(tint.rgb,clamp(alpha*tint.a*fade,0.,1.));
}
