#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:shatter.glsl>
uniform sampler2D Scene;
layout(location=0) in vec3 ray;
layout(location=1) in vec3 normal;
layout(location=2) in vec3 rest;
layout(location=3) in vec2 cut;
layout(location=4) flat in float shard;
layout(location=0) out vec4 fragColor;

const float PIXEL=1./16.;
float stroke(float distance,float halfWidth,float aa) { return clamp((halfWidth-distance)/aa+.5,0.,1.); }

/** The star that one blow leaves: spokes and broken rings around the point of impact. */
vec2 star(vec2 p,float size,float seed,float aa) {
    float r=length(p);
    if(r>size*1.25) return vec2(0.);
    const float SPOKES=9.;
    float a=atan(p.y,p.x)/TAU*SPOKES+SPOKES;
    float bent=a+.12*sin(r*90.+seed);
    float k=floor(bent),f=bent-k;
    vec3 here=random3(mod(k,SPOKES)*3.1+seed),next=random3(mod(k+1.,SPOKES)*3.1+seed);
    // Each spoke is moved a little, so that the star is never regular.
    float left=.30*here.x,right=1.+.30*next.x;
    float toLeft=abs(f-left),toRight=abs(f-right);
    float reach=mix(here.y,next.y,step(toRight,toLeft));
    float across=min(toLeft,toRight)*r*TAU/SPOKES;
    float spokes=stroke(across,.0042*(1.-.75*r/size),aa)*step(r,size*(.55+.7*reach));
    float ring=0.;
    for(int i=0;i<2;i++) {
        float radius=size*(i==0?.34:.68)*(.86+.28*mix(here.z,next.z,f));
        ring=max(ring,stroke(abs(r-radius),.0026,aa)*step(.28+.22*float(i),fract(here.z*7.+float(i)*.37)));
    }
    float heart=exp(-r*r/(size*size*.012));
    return vec2(max(spokes,ring*.85),heart);
}

void main() {
    vec3 N=normalize(normal);
    vec3 V=View.w>.5?View.xyz:normalize(-ray);
    if(dot(N,V)<=0.) discard;
    vec3 own=normalize(cross(dFdx(rest),dFdy(rest)));
    vec3 side=abs(own.y)>.8?vec3(1.,0.,0.):normalize(cross(vec3(0.,1.,0.),own));
    vec3 up=cross(own,side);
    float grain=length(fwidth(rest));

    float level=-1.,light=0.,heart=0.,web=0.,close=9.;
    int impacts=int(Screen.z+.5);
    for(int i=0;i<impacts;i++) {
        vec4 hit=Impacts[i];
        vec3 q=rest-hit.xyz;
        float far=length(q);
        float fresh=1.-smoothstep(2.4,3.8,hit.w);
        float open=1.-exp(-hit.w*11.);
        float reach=max(State.x>.004?.10+State.x*(.50+.95*State.x*State.x):0.,.25*fresh)*open;
        level=max(level,1.-far/max(reach,.001));
        close=min(close,far);
        // The blow runs outwards as a light along the cracks.
        float front=(far-hit.w*2.7)/.10;
        light=max(light,exp(-front*front)*exp(-hit.w*2.2));
        float size=.145*max(fresh,smoothstep(0.,.10,State.x))*open;
        if(size>.01 && far<size*1.3) {
            q-=own*dot(q,own);
            vec2 s=star(vec2(dot(q,side),dot(q,up)),size,float(i)*5.3+hit.x*13.,max(grain*.7,.0006));
            web=max(web,s.x);
            heart=max(heart,s.y*(.25+exp(-hit.w*3.)));
        }
    }
    level=max(level,State.x*4.-4.2);
    if(level<=0. && web<=0. && light<.01) discard;

    // Early cuts reach far, late ones stay close to the blow. Less health, more of both.
    float open=smoothstep(0.,.10,level-cut.y*.62);
    float aa=max(fwidth(cut.x),1e-3);
    float width=mix(.105,.045,clamp(cut.y*1.5,0.,1.))*mix(.75,1.25,clamp(level*1.4,0.,1.));
    float line=stroke(cut.x,width,aa)*min(1.,width/aa*1.6)*open;
    float halo=exp(-cut.x*cut.x*4.5)*open;
    line=max(line,web*step(0.,level+.35));

    // A piece that has come loose sits a little askew and shows the world a little shifted.
    vec3 r=random3(shard);
    float loose=smoothstep(.02,.25,level-.16-.42*r.x);
    vec3 facet=normalize(N+(r-.5)*.5*loose);
    float near=View.w>.5?.5:clamp(1.6/max(length(ray),.4),.08,1.2);
    vec2 uv=gl_FragCoord.xy*Screen.xy;
    vec4 behind=texture(Scene,uv+(r.yz-.5)*.030*near*loose);
    vec3 R=reflect(-V,facet);
    float rim=pow(1.-max(dot(facet,V),0.),3.);
    float shine=pow(max(dot(R,Sun.xyz),0.),26.)*Sun.w;
    vec3 sky=mix(vec3(.32,.36,.42),vec3(.86,.95,1.05),smoothstep(-.3,.8,R.y))*State.z;
    vec3 glass=behind.rgb*(.90+.24*r.y)+sky*(.05+.35*rim)+shine*.45;

    vec3 core=Core.rgb,edge=Edge.rgb;
    if(Core.w>.5 && Core.w<1.5) {
        vec3 hue=spectrum(dot(rest,vec3(.9,.7,.8))+dot(R,vec3(.35,.5,.2))+State.w*.07);
        core=mix(core,hue,.45);
        edge=mix(edge,hue*1.1,.65);
        glass=mix(glass,glass*(.7+.6*hue),.5);
    } else if(Core.w>3.5) {
        float field=.5+.5*sin(State.w*9.+rest.y*18.);
        glass=mix(glass,behind.rgb*.79+mix(edge,core,field)*.14,loose);
    } else if(Core.w>2.5) {
        glass=mix(behind.rgb,behind.rgb*.24+edge*.075,loose);
        vec2 shift=(mat3(ModelViewMat)*facet).xy*.007*loose;
        glass.rb+=.23*vec2(texture(Scene,uv-shift).r,texture(Scene,uv+shift).b);
    } else if(Core.w>1.5) {
        // Hot glass is brightest at its cuts and glows from inside.
        glass=mix(glass,behind.rgb*.62+edge*(.10+.30*halo),.7);
    }
    float beat=1.+.45*smoothstep(.70,.95,State.x)*pow(.5+.5*sin(State.w*8.),3.);
    float glow=Edge.w*State.y;
    vec3 added=(core*line*(.40+1.2*light)+edge*halo*(.26+1.0*light)*beat+core*heart*.55+edge*web*.20)*glow;
    // The cut itself is visible in full daylight too, where added light alone would drown.
    float solid=max(loose*.92,line*.45)*State.y;
    vec3 base=mix(behind.rgb,glass,loose);
    base=mix(base,core*(.35+.65*State.z),line*.45*(1.-.4*loose));
    added+=Screen.w*(edge*.25+core*line*1.2)*State.y;
    fragColor=vec4(base*solid+added,max(solid*behind.a,min(1.,dot(added,vec3(.4)))));
}
