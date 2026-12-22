#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:pearl.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in int kind;
layout(location=2) in vec4 info;
layout(location=0) out vec4 fragColor;

float hash(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
// Smooth noise that closes around the beam: x repeats after `turns` cells.
float noise(vec2 p,float turns) {
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    float a=mod(i.x,turns),b=mod(i.x+1.,turns);
    return mix(mix(hash(vec2(a,i.y)),hash(vec2(b,i.y)),f.x),mix(hash(vec2(a,i.y+1.)),hash(vec2(b,i.y+1.)),f.x),f.y);
}
// Light adds up over a dark background and still covers a bright sky.
void emit(vec3 light,float cover) {
    float s=info.x;
#ifdef HIDDEN
    // The marker stays readable behind leaves and grass.
    s*=kind==MARK?.5:.2;
#endif
    light*=s;
    if(max(max(light.r,light.g),light.b)<.0025) discard;
    fragColor=vec4(light,.85*clamp(cover*s,0.,1.));
}
float hair(float d,float width,float px) {
    float w=max(width,px*.8);
    return exp(-d*d/(w*w))*min(1.,.35+width/w);
}
// Light runs along the path to where the pearl will go. It rises slowly and ends with a soft edge.
float runner(float tick) {
    float q=fract(tick/11.-CLOCK*1.5);
    return q*q*q*q*q*smoothstep(1.,.93,q);
}

vec3 shade() {
    if(Color.r>=0.) return Color.rgb;
    float hue=0.;
    if(kind==LINE || kind==DASH) hue=uv.x/45.+info.w*.5;
    else if(kind==DOT) hue=info.y;
    else if(kind==GLOW) hue=length(uv)*.8;
    else if(kind==MARK || kind==RING || kind==WAVE) hue=atan(uv.y,uv.x)/TAU;
    else if(kind==CORE) hue=info.y/26.;
    else if(kind==TUBE) hue=uv.x+info.z/26.;
    // The clock starts over at 4096, a whole number of turns.
    return rainbow(hue-CLOCK*.25);
}

float top3(vec3 v) { return max(max(v.r,v.g),v.b); }
vec3 hair3(vec3 d,float width,float px) {
    float w=max(width,px*.8);
    return exp(-d*d/(w*w))*min(1.,.35+width/w);
}
// The parts that look different when the light is split. False leaves the rest to the ordinary colors.
bool split(vec3 tint,float glow) {
    if(kind==LINE && info.w<.5) {
        float x=uv.y,px=fwidth(x),turn=uv.x*.8+5.*log(1.+uv.x),far=fwidth(turn),run=info.y>.5?.3:runner(uv.x);
        // The rays leave the hand as one white line, open up, and meet again where the pearl falls.
        float swing=2.5*(.78+.22*sin(uv.x*.21-CLOCK*1.3))*smoothstep(0.,1.6,uv.x)*(info.y>.5?1.:info.z)*(1.-smoothstep(.5,1.6,far))*(1.-.8*run);
        vec3 rays=braid(x,turn-CLOCK*3.4,uv.x*.14-CLOCK*1.7,swing,.62,px);
        float veil=exp(-x*x*.16);
        emit(PRISM*rays*(1.15+.6*run)+tint*((veil-.0183)*(.20+.30*run)*glow+veil*.10)+hair(x,.6,px)*run*.7,max(top3(rays),veil*.5));
    } else if(kind==CORE) {
        float x=uv.y,px=fwidth(x),y=info.y,turn=y*.42,top=1.-info.z;
        top*=sqrt(top);
        float q=fract(y/17.-CLOCK*.85),run=q*q*q*q*smoothstep(1.,.94,q);
        float swing=2.9*(.66+.34*sin(y*.11-CLOCK*1.1))*smoothstep(0.,3.,y)*(1.-smoothstep(.5,1.6,fwidth(turn)))*(1.-.7*run);
        vec3 rays=braid(x,turn-CLOCK*3.,y*.06-CLOCK*1.5,swing,.85,px);
        float veil=exp(-x*x*.10);
        emit((PRISM*rays*(1.2+.5*run)+tint*((veil-.0074)*(.26+.3*run)*glow+veil*.10)+hair(x,.8,px)*run)*top,max(top3(rays),veil*.5)*top);
    } else if(kind==MARK) {
        float r=length(uv),px=fwidth(r);
        if(r>1.) discard;
        float a=atan(uv.y,uv.x),spin=Mark.y,edge=1.-smoothstep(.92,1.,r),beat=fract(CLOCK*.75);
        // Every ray draws its own rings. They drift apart and come together in white.
        vec3 drift=sin(CLOCK*1.9+THIRDS),angle=a+THIRDS*.16*(1.+.8*sin(CLOCK*.7));
        vec3 light=hair3(r-.80-.040*drift,.022,px)+hair3(r-.58+.030*drift,.030,px)*smoothstep(.15,.45,abs(sin(angle+spin*1.6)));
        light+=hair3(r-beat*(.86-.10*THIRDS/4.2),.03,px)*(1.-beat)*(1.-beat);
        float notch=hair(r-.91,.04,px)*smoothstep(.955,.985,abs(cos(2.*(a-spin)))),dot_=1.-smoothstep(.085-px,.085+px,r);
        float fill=(.08+.12*(1.-r)*(1.-r))*glow,veil=max(exp(-(r-.80)*(r-.80)*200.),exp(-(r-.58)*(r-.58)*200.)*.8)*.45;
        emit((PRISM*light+tint*(fill+veil*.3)+notch+dot_)*edge,(max(max(top3(light),veil),max(notch,dot_))+fill)*edge);
    } else if(kind==RING) {
        float r=length(uv),px=fwidth(r);
        vec3 rings=hair3(r-vec3(.86,.80,.74),.03,px)+.5*hair3(r-vec3(.64,.61,.58),.018,px);
        float haze=exp(-(r-.8)*(r-.8)*42.)*.28*glow*(1.-smoothstep(.9,1.,r));
        emit(PRISM*rings*1.4+tint*haze,top3(rings)*.8+haze*.4);
    } else if(kind==WAVE) {
        // The shock wave bends every color a little differently.
        float r=length(uv),px=fwidth(r);
        if(r>1.) discard;
        vec3 d=r-info.y*vec3(.93,.86,.79),rings=hair3(d,.016,px),wake=mix(exp(-d*40.),exp(d*11.),vec3(lessThan(d,vec3(0.))));
        vec3 light=wake*.40*glow*(1.-smoothstep(.92,1.,r));
        emit(PRISM*(rings*1.4+light),top3(rings)*.8+top3(light)*.45);
    } else return false;
    return true;
}

float triangle(vec2 p,float turn) {
    float c=cos(turn),s=sin(turn);
    p=mat2(c,s,-s,c)*p;
    return max(p.y,max(-.5*p.y+.8660254*p.x,-.5*p.y-.8660254*p.x));
}
// The other two markers. A split of light turns and shifts them a little for every ray.
float figure(int type,vec2 p,float px,float shift) {
    float r=length(p),a=atan(p.y,p.x),spin=Mark.y;
    if(type==1) {
        // Three arms are pulled into the middle, like the portal of a pearl.
        float q=fract(a*3./TAU+log(r+.10)*1.15+spin*3./TAU*1.6+shift*.30);
        float aa=min(.45,px/max(r,.05)*1.2),arm=smoothstep(0.,.12+aa,q)*pow(1.-q,1.7);
        float dust=pow(max(.5+.5*sin(a*9.+log(r+.1)*17.+spin*7.),0.),6.)*.35;
        float ring=hair(r-.88+(shift==0.?.018:.034)*sin(a*3.-spin*4.+shift*2.1),.020,px);
        return (arm*1.25+dust*arm)*smoothstep(.05,.22,r)*(1.-smoothstep(.60,.90,r))+ring;
    }
    // Two triangles turn against each other inside a broken ring, and a beam of light sweeps around.
    float turn=spin*.7+shift*.17,scale=.415*(1.+.03*sin(CLOCK*2.+shift*2.));
    float star=max(hair(triangle(p,turn)-scale,.020,px),hair(triangle(p,-turn+TAU*.5)-scale,.020,px));
    float ring=hair(r-.90-shift*.030,.022,px)*smoothstep(-.25,.05,cos(6.*a+6.*(spin*.5+shift*.12)));
    float core=hair(r-.19-shift*.030,.018,px),sweep=fract((a+spin*2.2)/TAU+shift*.03);
    return (star+core)*(.65+.8*pow(sweep,5.))+ring;
}
void draw(int type,vec3 tint,vec3 hot,float glow) {
    float r=length(uv),px=fwidth(r);
    if(r>1.) discard;
    float dot_=1.-smoothstep(.075-px,.075+px,r),beat=fract(CLOCK*.75),edge=1.-smoothstep(.95,1.,r);
    float pulse=hair(r-beat*.88,.028,px)*(1.-beat)*(1.-beat)*.6;
    float fill=(.07+.14*(1.-r)*(1.-r))*glow;
    vec3 light;
    float cover;
    if(Color.r<0.) {
        vec3 rays=vec3(figure(type,uv,px,-1.),figure(type,uv,px,0.),figure(type,uv,px,1.));
        cover=top3(rays);
        light=PRISM*rays*1.25;
    } else {
        cover=figure(type,uv,px,0.);
        light=tint*cover*1.1+hot*cover*cover*.4;
    }
    emit((light+tint*(fill+pulse)+hot*dot_*1.1)*edge,(max(cover*.95,dot_)+fill+pulse*.5)*edge);
}

void main() {
    vec3 tint=shade(),hot=mix(tint,vec3(1.),.65);
    float glow=Look.z;
    int type=int(Mark.z+.5);
    if(kind==MARK && type>0) {
        draw(type,tint,hot,glow);
        return;
    }
    if(Color.r<0. && split(tint,glow)) return;
    if(kind==LINE) {
        float x=uv.y,px=fwidth(x),core=hair(x,.95,px),run=info.y>.5?.45:runner(uv.x);
        float halo=(exp(-x*x*.2)-.0067)*(.32+.35*run)*glow;
        float heart=hair(x,.5,px)*(.35+.65*run);
        // A soft veil of the color under the light. It gives the line a clear edge in front of a bright sky.
        float veil=exp(-x*x*.42);
        emit(tint*(core*(.62+.7*run)+halo+veil*.24)+hot*heart*(.55+.6*run),max(core,veil*.62));
    } else if(kind==DASH) {
        float x=uv.y,px=fwidth(x),q=abs(fract(uv.x*.55-CLOCK*1.2)-.5),along=fwidth(uv.x*.55);
        float dash=1.-smoothstep(.24-along,.24+along,q);
        float core=hair(x,.95,px)*dash;
        emit(mix(tint,hot,.35)*core+tint*(exp(-x*x*.2)-.0067)*.12*glow,max(core,exp(-x*x*.42)*dash*.5));
    } else if(kind==DOT) {
        float r=dot(uv,uv);
        if(r>1.) discard;
        float halo=(1.-r)*(1.-r),core=exp(-r*16.);
        float ball=smoothstep(.02,.45,halo);
        emit(tint*(halo*halo*.45*glow+ball*.62)+hot*core*1.1,max(core,ball*.75));
    } else if(kind==MARK) {
        float r=length(uv),px=fwidth(r);
        if(r>1.) discard;
        float a=atan(uv.y,uv.x),spin=Mark.y;
        float edge=1.-smoothstep(.9,1.,r);
        float ring=hair(r-.80,.022,px);
        // Two arcs turn one way, four notches turn the other way.
        float arcs=hair(r-.58,.034,px)*smoothstep(.15,.45,abs(sin(a+spin*1.6)));
        float notch=hair(r-.91,.045,px)*smoothstep(.955,.985,abs(cos(2.*(a-spin))));
        float beat=fract(CLOCK*.75);
        float pulse=hair(r-beat*.8,.03,px)*(1.-beat)*(1.-beat)*.9;
        float dot_=1.-smoothstep(.085-px,.085+px,r);
        float fill=(.07+.10*(1.-r)*(1.-r)+.10*exp(-r*r*14.))*glow*edge;
        float solid=max(max(ring,arcs),max(notch,dot_));
        float veil=max(exp(-(r-.80)*(r-.80)*260.),exp(-(r-.58)*(r-.58)*200.)*.8)*.45*edge;
        emit(tint*(ring+arcs*.9+pulse+fill)+hot*(notch+dot_+.35*(ring+arcs))+tint*veil*.3,max(solid*.95,veil)+fill+pulse*.5);
    } else if(kind==RING) {
        float r=length(uv),px=fwidth(r);
        float ring=hair(r-.84,.03,px)+.5*hair(r-.66,.018,px);
        float haze=exp(-(r-.8)*(r-.8)*42.)*.28*glow*(1.-smoothstep(.9,1.,r));
        emit(tint*(ring+haze)+hot*ring*.7,ring*.8+haze*.4);
    } else if(kind==GLOW) {
        float r=length(uv);
        if(r>1.) discard;
        float soft=(1.-r)*(1.-r);
        float rays=exp(-abs(uv.x)*26.)*(1.-abs(uv.y))+exp(-abs(uv.y)*26.)*(1.-abs(uv.x));
        emit(tint*soft*(.35+.55*glow)+hot*(exp(-r*r*42.)*.7+rays*soft*.55),soft*.35);
    } else if(kind==CORE) {
        float x=uv.y,px=fwidth(x),y=info.y;
        float top=1.-info.z;
        top*=sqrt(top);
        float q=fract(y/17.-CLOCK*.85),run=q*q*q*q*smoothstep(1.,.94,q);
        float core=hair(x,.95,px),halo=(exp(-x*x*.09)-.0121)*(.30+.25*run)*glow;
        emit((tint*(core*(.75+.6*run)+halo+exp(-x*x*.42)*.22)+hot*hair(x,.5,px)*(.5+.5*run))*top,max(core,exp(-x*x*.42)*.6)*top);
    } else if(kind==TUBE) {
        float v=info.y,y=info.z;
        float streaks=noise(vec2(uv.x*18.,y*.55-CLOCK*3.1),18.)*noise(vec2(uv.x*9.+3.,y*.23-CLOCK*1.7),9.);
        // Both sides of the beam melt into the air.
        float edge=1.-smoothstep(.62,1.,info.w),rim=info.w*info.w*info.w*edge*1.6;
        float fall=(1.-v)*(1.-v)*smoothstep(0.,.05,v);
        float light=(streaks*streaks*2.6*edge+rim*.55+.05*edge)*fall*(.45+.55*glow);
        emit(mix(tint,hot,streaks*.5)*light,light*.45);
    } else {
        float r=length(uv),px=fwidth(r);
        if(r>1.) discard;
        float d=r-info.y*.93,ring=hair(d,.014,px);
        float wake=d<0.?exp(d*9.):exp(-d*60.);
        float light=wake*.42*glow*(1.-smoothstep(.92,1.,r));
        emit(tint*(ring+light)+hot*ring*.6,ring*.8+light*.45);
    }
}
