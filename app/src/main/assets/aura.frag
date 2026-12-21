#version 300 es
precision highp float;
in vec2 uv;
out vec4 colour;
uniform float T;
uniform vec4 crop;
uniform sampler2D tex0,body,face,hair,backHair,leftArm,rightArm,shade,shade2,hairShade;
uniform sampler2D noiseTex;
const float PI=3.141592653589793;
const float TAU=6.283185307179586;
float sq(float x){return x*x;}
vec2 rotate(vec2 p,float a){float s=sin(a),c=cos(a);return vec2(c*p.x-s*p.y,s*p.x+c*p.y);}
float bell(float x){return exp(-x*x);}
float nz(vec2 p){return texture(noiseTex,p/256.).r;}
float cloud(vec2 p){return 0.53*nz(p)+0.255*nz(p*2.12)+0.14*nz(p*4.14)+0.075*nz(p*9.03);}
vec4 layer(sampler2D tex,vec2 p,vec2 pos,vec2 size){
    vec2 q=(p-pos)*vec2(1,-1)/size+.5;
    if (min(q.x,q.y)<0. || max(q.x,q.y)>1.) return vec4(0);
    return texture(tex,q);
}
vec3 over(vec3 col,vec4 top){return mix(col,top.rgb,top.a);}
vec3 hash(vec2 p){
    vec3 p3=fract(p.xyx*vec3(.1031,.1030,.0973));
    p3+=dot(p3,p3.yxz+33.33);
    return fract((p3.xxy+p3.yzz)*p3.zyx);
}
vec3 sparks(vec2 p,float cell,float size,float speed,float seed){
    vec2 a=p/cell+vec2(seed,seed*7.-speed*T/TAU);
    a.x-=.25*sin(T*2.+seed+p.y*.003);
    vec2 id=floor(a);
    vec3 h=hash(vec2(id.x,mod(id.y,speed)));
    vec2 q=(fract(a)-.5)+(h.xy-.5)*.65;
    q+=.07*vec2(cos(T*2.+h.z*17.),sin(3.*T+h.y*7.));
    vec2 r=rotate(q*cell,.4*(h.y-.5)+.28*sign(p.x));
    float w=size*(.46+.95*h.x);
    float d=length(r/vec2(w,w*(1.5+h.z*4.)));
    float strength=exp(-d*d*1.4)+.17*exp(-d*.6);
    float glow=(.2+.8*sq(sin(T*3.+16.*h.z)))*(.28+.72*h.y);
    return mix(vec3(.47,.74,1.32),vec3(1.35,.63,.28),step(.74,h.z))*strength*glow;
}
vec3 flames(vec2 p,float t){
    vec2 q=p/vec2(119.,350.);
    vec2 orbit=vec2(cos(t),sin(t));
    vec2 wobble=vec2(cloud(q*1.5+2.*orbit+51.),cloud(q*1.68-1.4*orbit+127.));
    q+=2.7*(wobble-.5);
    q.x+=.40*sin(1.9*q.y-t*2.)+.11*sin(3.8*q.y-t*3.);
    float f=cloud(q+vec2(2.*cos(t),-1.5*sin(t)));
    float f2=cloud(q*1.7+vec2(1.6*sin(2.*t),1.4*cos(2.*t)));
    float rise=(.5+.5*sin(q.y*2.9-4.*t+.9*f2));
    float field=abs(p.x+.035*p.y+70.)- (435.-min(.17*p.y,20.)+80.*sin(.005*p.y-2.*t));
    float trail=bell((field+135.*(f2-.5))/263.);
    vec3 tint=mix(vec3(1.0,.406,.1),vec3(.28,.53,1.08),smoothstep(-.55,.05,p.y/940.+.43*f2+.18));
    tint=mix(tint,vec3(1.,.52,.19),smoothstep(.58,.91,f2)*.77);
    float fine=bell((f-.527)*36.)*.13+bell((f-.55)*10.)*.15;
    float vol=.23*f+.37*smoothstep(.45,.84,f);
    return tint*trail*(fine+vol)*(.60+.57*rise);
}
vec3 streams(vec2 p,float t){
    vec3 energy=vec3(0.);
    for (int k=0;k<9;k++){
        float j=float(k);
        float side=(k%2==0)?1.:-1.;
        float phase=t*(1.+float(k%3))+j*3.937;
        float y=p.y*.0032;
        float speed=y*1.72-phase*2.;
        float x=(p.x+84.)*side;
        float warp=sin(1.36*y+1.85*j+.28*sin(phase))*49.+14.*sin(y*3.17-t*3.+j);
        float r=x-(340.+j*38.+warp+.055*p.y+36.*cos(phase));
        float fade=pow(.5+.5*cos(speed+j),5.)*(.46+.54*sq(sin(phase*.5+j)));
        float thick=1.4+3.6*fade+1.6*sin(y*5.-t*2.)*.55;
        vec3 tint= (k==1||k==4||k==7)?vec3(1.,.51,.21):vec3(.41,.66,1.);
        energy+=tint*fade*(.45*bell(r/thick)+.22*bell(r/(thick*3.))+.16*bell(r/48.));
    }
    return energy;
}
void main(){
    vec2 p=crop.xy+vec2(uv.x-.5,.5-uv.y)*crop.zw;
    vec2 orb=vec2(cos(T),sin(T));
    float breathe=sin(T*3.)*.82+.18*sin(T*6.-.32);
    float pulse=.5+.5*sin(T*4.+.5*sin(T));
    vec2 w=p;
    vec2 b=p-vec2(2.2*sin(2.*T),5.5*breathe)*smoothstep(-1100.,-180.,p.y);
    b.x/=1.+.005*breathe*bell((b.y+360.)/500.);
    vec2 h=rotate(b-vec2(-105,12),.014*sin(2.*T)+.0031*sin(5.*T))+vec2(-105,12);
    vec2 hairP=h;
    float tip=smoothstep(235.,931.,h.y);
    hairP.x+=tip*(7.*sin(T*4.+h.x*.011-h.y*.009)+1.6*sin(T*7.+h.y*.022)+4.*sin(T*2.));
    hairP.y+=tip*(5.*cos(T*4.+h.x*.016-h.y*.008)+3.*cos(T*2.+h.x*.01));
    vec2 aR=rotate(b-vec2(306.,-249.),.012*sin(T*3.-1.)+.007*sin(2.*T))+vec2(306.,-249.);
    vec2 aL=rotate(b-vec2(-408.,-342.),-.011*sin(T*3.-.6)+.007*sin(T*2.))+vec2(-408.,-342.);
    vec3 col=texture(tex0,clamp(vec2(.5)+vec2(.88,-.81)*w/vec2(5120,2160),.01,.99)).rgb;
    vec2 fog=w/vec2(365,520)+vec2(1.1*cos(T),1.45*sin(T))+116.;
    float mist=cloud(fog+vec2(.32*sin(T*3.+w.y*.0035),.1));
    float mask=bell((w.x+48.)/873.)*bell((w.y-231.)/1150.);
    col=col*.78+vec3(.20,.30,.53)*mist*mask;
    vec4 sh=layer(shade,b,vec2(0,42),vec2(2072,2260));
    vec4 sh2=layer(shade2,b,vec2(0,42),vec2(3600,2712));
    vec4 sh3=layer(hairShade,hairP,vec2(-106.578,480.527),vec2(1446,1362));
    col+=(sh.rgb*sh.a*.52+sh2.rgb*sh2.a*.33+sh3.rgb*sh3.a*.48)*(.52+.32*pulse+.36*mist);
    col+=flames(w,T)*(.57+.17*sin(T*3.-w.y*.005));
    vec3 trail=streams(w,T);
    col+=trail;
    vec3 c=over(col,layer(backHair,hairP,vec2(-106.578,524.829),vec2(1446,1362)));
    c=over(c,layer(leftArm,aL,vec2(-656.555,-668.615),vec2(1051,1051)));
    c=over(c,layer(body,b,vec2(-109.20,-385.5),vec2(1134,1405)));
    c=over(c,layer(rightArm,aR,vec2(568.50,-656.657),vec2(982,1382)));
    c=over(c,layer(face,h,vec2(-152.444,152.554),vec2(583,530)));
    c=over(c,layer(hair,hairP,vec2(-106.578,524.829),vec2(1446,1362)));
    float light=dot(c,vec3(.21,.66,.13));
    float flash=bell((w.y-.20*w.x-1040.*sin(T+.3))/140.);
    c*=vec3(1.,.97,.977)*(.96+.10*pulse+.07*flash);
    c+=vec3(.48,.76,1.)*(.09+.13*flash+.09*pulse)*light*light;
    float front=1.-smoothstep(-880.,-90.,w.y);
    c+=flames(vec2(w.x*1.37,w.y-210.),T+3.2)*(.06+.25*front);
    c+=trail*.19;
    vec2 eye=rotate(h-vec2(-183.6,174.),-.45);
    float iris=pow(max(0.,cos(2.*T-.35)),14.);
    c+=vec3(.29,.53,1.)*iris*(.35*bell(eye.y/23.)*bell(eye.x/48.)+.65*bell(eye.y/1.65)*bell(eye.x/92.));
    c+=sparks(w,98.,.94,17.,2.)*.90+sparks(w,175.,1.85,13.,21.)*1.14+sparks(w,312.,3.1,11.,46.)*1.13;
    c+=sparks(w.yx*vec2(1,-1),218.,.72,7.,89.)*.35;
    c=pow(max(c,vec3(0.)),vec3(1.07));
    colour=vec4(c,1);
}
