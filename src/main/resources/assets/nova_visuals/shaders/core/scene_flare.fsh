#version 330
#extension GL_ARB_separate_shader_objects : require
// What the sun or the moon does in the glass of the camera: rays, a thin line, and a row of small lights that wanders when the camera turns. All of
// it goes away while a palm or a cloud stands in front of the sun.
#include <nova_visuals:scene_light.glsl>
float hash(float n) { return fract(sin(n*127.1+3.7)*43758.5453); }
float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float noise(vec2 p) {
    vec2 i=floor(p),f=p-i;
    f=f*f*(3.-2.*f);
    return mix(mix(hash(i),hash(i+vec2(1.,0.)),f.x),mix(hash(i+vec2(0.,1.)),hash(i+1.),f.x),f.y);
}
mat2 turn(float a) { return mat2(cos(a),sin(a),-sin(a),cos(a)); }
uniform sampler2D Depth;
uniform sampler2D Scene; // the small picture of everything bright
layout(location=0) out vec4 fragColor;

/** A round light in the glass: almost even, with a rim that is a little brighter. */
vec3 ghost(vec2 p,float size,float soft,float rim) {
    float r=length(p)/size;
    vec3 k=vec3(r*.975,r,r*1.03);
    return smoothstep(1.+soft,1.-soft,k)*(1.-rim+rim*smoothstep(.30,1.,k));
}
void main() {
    vec2 size_=vec2(textureSize(Depth,0)),at=gl_FragCoord.xy/size_,wide=vec2(size_.x/size_.y,1.);
    float t=light_.ModelViewMat[0].x,packed_=light_.TextureMat[3].z;
    vec3 warm=vec3(floor(packed_/65536.),mod(floor(packed_/256.),256.),mod(packed_,256.))/255.;
    vec2 sun=light_.TextureMat[3].xy/light_.ColorModulator.xy-light_.ColorModulator.zw;
    // How much of the sun one sees between the leaves.
    float seen=0.;
    vec2 disc=vec2(.030)/light_.ColorModulator.xy;
    for (int i=0;i<24;i++) {
        float r=sqrt((float(i)+.5)/24.),w=float(i)*2.39996;
        vec2 q=(sun+vec2(cos(w),sin(w))*r*disc)*.5+.5;
        // Outside of the picture nobody knows, there it stays free.
        seen+=q.x<.0||q.x>1.||q.y>1.?.55:step(light_.TextureMat[0].w,.05/max(textureLod(Depth,q,0.).r,1e-6));
    }
    seen/=24.;
    vec2 q=clamp(sun*.5+.5,.004,.996);
    float bright=textureLod(Scene,q,0.).g+textureLod(Scene,q+vec2(.004,0.),0.).g+textureLod(Scene,q-vec2(.004,0.),0.).g;
    seen*=mix(.25,1.,smoothstep(.0,.05,bright));
    // The camera follows the cursor: it is strongest when it turns to the sun.
    vec2 pull=vec2(light_.TextureMat[1].w,light_.TextureMat[2].w);
    float turned=smoothstep(1.5,.25,length((pull-clamp(sun,-1.,1.))*vec2(1.,.55)));
    // Above 1 it is the large flare of a sun in a dark sky.
    float grand=step(1.001,light_.ModelViewMat[0].w),power=seen*(mix(.30,.62,grand)+mix(.70,.38,grand)*turned)*(light_.ModelViewMat[0].w-grand);
    if (power<.004) discard;
    vec2 p=(at*2.-1.)*wide,s=sun*wide,m=vec2(pull.x*.24,pull.y*-.12),r=p-s;
    float far=length(r),a=atan(r.y,r.x);
    vec3 c=vec3(0.);
    // The light itself: a white middle, an amber glow around it and many soft rays of different length.
    float cool=smoothstep(-.1,.2,warm.b-warm.r);
    vec3 amber=mix(vec3(1.,.52,.16),warm*vec3(.55,.75,1.),cool),ember=mix(vec3(.80,.20,.07),warm*vec3(.30,.42,.80),cool);
    c+=mix(warm,vec3(1.),.5)*exp(-far*far*260.)*1.1+mix(warm,amber,.45)*exp(-far*15.)*.95+amber*exp(-far*6.2)*.34+ember*exp(-far*2.3)*.17;
    float sway=.12*sin(t*.13),reach=.75+.25*cos(a*3.+1.3+sway);
    float star=pow(.5+.5*cos(a*7.+1.+sway),10.)*exp(-far*4.6/reach)+pow(.5+.5*cos(a*11.+2.6-sway),14.)*exp(-far*5.8/reach)*.85
        +pow(.5+.5*cos(a*17.-.7),9.)*exp(-far*8.5)*.75+pow(.5+.5*cos(a*29.+.4),6.)*exp(-far*12.)*.5;
    c+=mix(amber,warm,exp(-far*7.))*star*.62*smoothstep(0.,.05,far);
    if (grand>.5) {
        // Long sharp rays, a line across the whole glass and a light far around, all in the color of the sun.
        const int RAYS=8;
        const vec3 RAY[RAYS]=vec3[](vec3(1.84,.46,1.),vec3(.66,.52,.9),vec3(3.10,.50,.8),vec3(-.36,.40,.8),vec3(-.72,.44,.9),vec3(-1.83,.50,1.),vec3(2.52,.30,.5),vec3(-2.42,.34,.5));
        for (int i=0;i<RAYS;i++) {
            vec2 e=vec2(cos(RAY[i].x+sway*.25),sin(RAY[i].x+sway*.25));
            float x=dot(r,e),y=abs(dot(r,vec2(-e.y,e.x))),k=1.-x/RAY[i].y;
            if (x<=0. || k<=0.) continue;
            c+=mix(amber,warm,k*k)*exp(-y/(.0011+.0042*k*k))*k*k*RAY[i].z*.85;
        }
        c+=amber*(exp(-abs(r.y)*30.)*.12+exp(-abs(r.y)*130.)*.22)*exp(-abs(r.x)*1.15);
        c+=ember*(exp(-far*3.6)*.10+exp(-far*1.5)*.03);
    }
    // The row of lights. Each has its place between the sun and the other side, and how far beside that line it is.
    vec2 axis=s-m,beside=vec2(axis.y,-axis.x);
    const int MANY=11;
    const vec4 LIGHT[MANY]=vec4[](vec4(.40,.02,.105,.30),vec4(-.08,.02,.220,.075),vec4(.66,.54,.066,.17),vec4(.79,.74,.070,.13),vec4(.57,.66,.058,.13),
        vec4(1.01,1.30,.075,.085),vec4(-.09,.57,.070,.075),vec4(-.43,-.03,.020,.42),vec4(-.63,-.02,.076,.20),vec4(-.98,0.,.190,.060),vec4(-1.15,.10,.600,.050));
    const vec3 TONE[MANY]=vec3[](vec3(1.,.56,.14),vec3(.86,.26,.10),vec3(.92,.36,.16),vec3(.86,.32,.16),vec3(.95,.42,.18),
        vec3(.80,.30,.14),vec3(.80,.34,.14),vec3(1.,.66,.20),vec3(.95,.40,.15),vec3(.80,.36,.12),vec3(.75,.20,.07));
    if (grand>.5) {
        // A chain of round lights, large pale ones and small bright ones, on the line through the middle of the glass.
        for (int i=0;i<26;i++) {
            float n=float(i),h=hash(n+3.),g=hash(n+31.),x=.76-1.80*(n+.7*h)/26.;
            bool dot_=i%2==1;
            float size=dot_?.007+.013*g:.026+.050*g*g;
            vec2 o=p-m*.6-axis*x-beside*(h-.5)*.045;
            if (dot(o,o)>size*size*2.6) continue;
            c+=mix(amber,warm,g*.6)*ghost(o,size,.08,.38)*(dot_?.20+.30*h:.085+.075*h);
        }
        vec2 o=p-m*.6+axis*.28;
        c+=amber*(ghost(o,.150,.05,.75)*.075+ghost(o-axis*.05,.215,.04,.90)*.030);
        // One of them is a small star.
        o+=axis*.10;
        c+=warm*(exp(-dot(o,o)*9000.)*.85+exp(-dot(o,o)*900.)*.25);
    } else for (int i=0;i<MANY;i++) {
        vec4 k=LIGHT[i];
        vec2 o=p-m-axis*k.x-beside*k.y;
        if (dot(o,o)>k.z*k.z*2.6) continue;
        c+=mix(TONE[i],warm*dot(TONE[i],vec3(.5)),cool)*ghost(o,k.z,i==10?.55:i==1||i==9?.22:.09,i==7?0.:.42)*k.w;
    }
    if (grand<.5) {
    // On the far side a small spark, white and green, with a trail that goes on to the edge.
    vec2 along=normalize(axis+1e-5),o=turn(.18)*(p-m+axis*.98);
    vec2 v=vec2(dot(o,along),dot(o,vec2(along.y,-along.x)));
    c+=vec3(.80,1.,.86)*exp(-dot(v*vec2(34.,78.),v*vec2(34.,78.)))*.95+vec3(.30,.75,.62)*exp(-dot(v*vec2(15.,30.),v*vec2(15.,30.)))*.38;
    c+=mix(vec3(.62,.44,.34),warm*.5,cool)*exp(-abs(v.y)*(46.-20.*min(abs(v.x),1.)))*smoothstep(.02,-.10,v.x)*exp(v.x*2.4)*.20;
    // A short one close to the sun, green and yellow.
    v=turn(.5)*(p-m-axis*1.59);
    c+=mix(vec3(.55,.62,.14),warm*.5,cool)*exp(-dot(v*vec2(13.,34.),v*vec2(13.,34.)))*.26;
    }
    // Dust on the glass: round soft lights, brighter the closer they are to the sun.
    for (int i=0;i<16;i++) {
        float n=float(i),size=.016+.050*pow(hash(n+71.),2.);
        vec2 at_=(vec2(hash(n+5.),hash(n+23.))*2.-1.)*wide*vec2(1.,.92)-m*(.25+.5*hash(n+41.));
        vec2 v=p-at_;
        if (dot(v,v)>size*size*2.) continue;
        float close=exp(-length(at_-s)*1.55);
        c+=mix(warm,amber,.6)*ghost(v,size,.16,.45)*close*(.10+.13*hash(n+9.))*(.75+.25*sin(t*.6+n*2.));
    }
    fragColor=vec4(min(c*power,1.),1.);
}