#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

layout(location=0) out vec2 uv;
layout(location=1) out vec4 tint;
layout(location=2) flat out vec3 surface; // part, glow, time
layout(location=3) flat out vec3 edgeColor;
layout(location=4) out float span;
layout(location=5) out vec3 localPos;
const float TAU=6.28318530718;
vec2 unit(float a) {return vec2(cos(a),sin(a));}
mat2 turn(float a) {vec2 u=unit(a); return mat2(u.x,u.y,-u.y,u.x);}
vec3 seed(float i) {
    vec3 p=fract(i*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
}
vec3 orbit(float i,float a,float t) {
    float tilt=.76+.17*sin(t*.64+i*2.);
    vec3 p=vec3(cos(a),sin(a)*tilt,.72*sin(a));
    p.xz=turn(i*TAU/3.+t*.31)*p.xz;
    return p+vec3(0.,.99,0.);
}
vec3 polar(float angle,float radius,float y) {
    vec2 p=unit(angle)*radius;
    return vec3(p.x,y,p.y);
}
// Shared endpoints make forks follow the moving bolt without opening cracks.
vec3 arcPoint(float i,int j,float t) {
    float u=float(j)/24.;
    float az=TAU*i/6.+.68*t+u*1.48+.24*sin(i*7.+u*5.+t*3.);
    float y=mix(1.55+.38*cos(3.*t+i*8.),.055,u);
    float phase=t*8.+i*.64;
    float id=101.*i+float(j);
    vec3 jitter=mix(seed(id+floor(phase)*37.),seed(id+(floor(phase)+1.)*37.),smoothstep(.12,.94,fract(phase)));
    return polar(az,.63+.31*u,y)+(jitter-.5)*vec3(.26,.19,.26)*sin(u*3.141593);
}
vec3 forkPoint(float i,int j,float branch,vec3 start,float t) {
    float u=float(j)/8.;
    vec3 delta=polar(i*TAU/6.+t*.68+branch*1.84,.46,-.38);
    return start+u*delta+min(1.,float(j))*.18*(seed(float(j)+31.*i+branch*81.)-.5);
}
void main() {
    int q=gl_VertexIndex/4,c=gl_VertexIndex%4;
    vec2 st=vec2(c==1||c==2?1.:0.,c>=2?1.:0.);
    vec2 corner=st*2.-1.;
    float mode=TextureMat[0].w,scale=TextureMat[1].x,t=ColorModulator.w;
    // Evaluate all geometry in the same unit space, including view-facing
    // ribbons, flame samples, orbit tangents and particle sprites.
    vec3 origin=(ModelOffset+vec3(0.,TextureMat[1].w,0.))/scale;
    mat3 view=mat3(ModelViewMat);
    vec3 core=ColorModulator.rgb;
    edgeColor=TextureMat[0].rgb;
    tint=vec4(core,TextureMat[1].y);
    surface=vec3(0.,TextureMat[1].z,t);
    uv=corner;
    span=1.;
    localPos=vec3(0.);
    vec3 p;
    vec2 billboard=vec2(0.);
    const int pathQuads=3*192*2;
    if (mode==0. && q<pathQuads+3) {
        // Three inclined comet paths with independently moving heads.
        bool head=q>=pathQuads;
        float i=float(head?q-pathQuads:q/384);
        float u=head?0.:(float((q/2)%192)+st.x)/192.;
        float a=(1.92+.21*i)*t+2.09*i-TAU*u;
        p=orbit(i,a,t);
        tint.rgb=mix(core,edgeColor,.5+.5*sin(i*2.1-u*3.+t*.73));
        if(head) {
            surface.x=1.;
            billboard=corner*.205;
        } else {
            // Anchor both halves to the same centreline. Limit only the
            // inside glow to the radius of the projected turn at grazing angles.
            vec3 v=view*(origin+p);
            vec3 left=view*(origin+orbit(i,a-.04,t));
            vec3 right=view*(origin+orbit(i,a+.04,t));
            vec2 prev=v.xy-left.xy*(v.z/min(-.001,left.z));
            vec2 next=right.xy*(v.z/min(-.001,right.z))-v.xy;
            vec2 d=prev+next;
            float bend=2.*(prev.x*next.y-prev.y*next.x)/max(1.e-10,length(prev)*length(next)*length(d));
            float side=float(q%2)-1.+st.y;
            float k=max(0.,side*bend*.108);
            float extent=inversesqrt(1.+1.5*k*k);
            billboard=vec2(-d.y,d.x)/max(.00001,length(d))*(.108*side*extent);
            uv=vec2(u,side*max(.35,extent));
            span=side;
        }
    } else if (mode==1. && q==0) {
        p=vec3(corner.x,.0,corner.y)*1.34;
        p.y=.028;
        surface.x=7.;
    } else if (mode==1. && q<=40) {
        // Back-to-front view slices through a player-local volume. World
        // depth clips each sample independently against feet, body and terrain.
        vec3 extent=vec3(1.08,.94,1.08);
        vec3 up=view[1];
        vec3 halfSize=sqrt(max(vec3(0.),1.-up*up))*extent.x+extent.y*abs(up);
        vec3 offset=transpose(view)*(vec3(corner,(float(q)-.5)/20.-1.)*halfSize);
        p=vec3(0.,.94,0.)+offset;
        localPos=p;
        span=halfSize.z;
        surface.x=2.;
    } else if (mode==1. && q<=65) {
        // Larger plumes draw inwards, shorter ones lick around the outside.
        // Keep their roots in world space, including at high camera pitch.
        float i=float(q-41);
        bool outer=i>=12.;
        vec3 rnd=seed(73.+i);
        float a=(i+.44*rnd.x)*TAU/(outer?13.:12.)+.17*t;
        float phase=rnd.y*TAU;
        float flare=.5+.28*sin(4.9*t+phase)+.22*sin(7.4*t+2.*a);
        float height=(outer?.62:1.15)+flare*(outer?.54:.73);
        float r=(outer?.83:.60)+.09*(rnd.z-.5)-.14*st.y;
        p=polar(a+.09*st.y,r,.026+st.y*height);
        float width=(outer?.247:.333)*(.88+.26*rnd.y);
        p+=vec3(view[0].x,0.,view[2].x)*corner.x*width;
        uv=vec2(corner.x,st.y);
        localPos=vec3(phase,i*9.42,rnd.x);
        tint.a*=(outer?.81:.93)*smoothstep(.08,.45,length(view[1].xy));
        surface.x=12.;
    } else if(mode==1.) {
        vec3 rnd=seed(float(q)+59.);
        float cycle=fract(rnd.y+t*(.62+.62*rnd.z));
        float drift=3.4*t+TAU*rnd.x+cycle*4.;
        float a=rnd.x*TAU+.17*t+.26*cycle+.08*sin(drift);
        float r=(.55+.37*rnd.y+.18*cycle+.057*sin(drift*1.17));
        p=polar(a,r,.18+cycle*(1.24+1.06*rnd.z));
        tint.a*=smoothstep(.0,.12,cycle)*(1.-smoothstep(.54,1.,cycle))*(.74+.26*sin(drift*3.));
        tint.rgb=mix(core,edgeColor,cycle*cycle);
        billboard=turn(.36*sin(drift)-.18)*(corner*vec2(.024+.024*rnd.x,.038+.075*rnd.z*rnd.z));
        surface.x=13.;
    } else if (mode==2. && q==0) {
        surface.x=3.;
        // The square is larger than the rings, so that their glow ends before its sides.
        uv=corner*1.35;
        vec2 sigil=turn(t*.21)*uv*1.12;
        p=vec3(sigil.x,.036,sigil.y);
    } else if (mode==2. && q<=72) {
        bool halo=q<=8;
        float i=float(halo?q-1:(q-9)/8);
        float a=i*TAU/8.+t*.62;
        float wave=.5+.5*sin(i*2.3562+1.87*t);
        p=polar(a,.89,.48+.51*wave);
        tint.rgb=mix(core,edgeColor,wave);
        if(halo) {
            surface.x=4.;
            billboard=corner*.32;
        } else {
            // Eight triangles per hovering crystal. Use a shared tip.
            int face=(q-9)%8;
            float b=float(face%4)*TAU*.25+2.1*t+i;
            vec3 first=polar(b,.092,0.),second=polar(b+TAU*.25,.092,0.);
            vec3 tip=vec3(0.,face<4?.21:-.155,0.);
            vec3 n=normalize(cross(second-first,tip-first))*(face<4?-1.:1.);
            vec3 v=view*(origin+p);
            float light=dot(view*n,normalize(vec3(-.46,.82,.48)));
            float shine=pow(max(0.,dot(view*n,normalize(normalize(-v)+normalize(vec3(.2,.82,.48))))),12.);
            if(dot(view*n,v)>0.) tint.a=0.;
            tint.rgb=mix(tint.rgb*(.64+.35*light),vec3(1.),min(.92,.76*pow(max(0.,light),5.)+.84*shine));
            p+=mix(mix(first,second,st.x),tip,st.y);
            surface.x=5.;
            uv=vec2(st.x*(1.-st.y),st.y);
        }
    } else if(mode==3. && q<246) {
        bool flash=q>=240;
        float i=float(flash?q-240:q/40);
        int seg=q%40;
        float pulse=.5+.5*sin(12.*t+1.81*i+sin(4.*t+i));
        tint.rgb=mix(core,edgeColor,.5+.48*sin(i*1.7+t*2.8));
        tint.a*=.42+.58*pulse;
        if(flash) {
            p=arcPoint(i,0,t);
            surface.x=1.;
            billboard=corner*(.135+.12*pulse);
        } else {
            vec3 start,end;
            if(seg<24) {
                start=arcPoint(i,seg,t);
                end=arcPoint(i,seg+1,t);
            } else {
                int branch=(seg-24)/8;
                vec3 root=arcPoint(i,7+branch*8,t);
                start=forkPoint(i,seg%8,float(branch),root,t);
                end=forkPoint(i,seg%8+1,float(branch),root,t);
                tint.a*=.80-.085*float(seg%8);
            }
            vec2 delta=(view*(end-start)).xy;
            float len=max(.0001,length(delta));
            vec2 dir=delta/len;
            float w=seg<24?.057:.031;
            p=mix(start,end,st.x);
            billboard=w*(dir*corner.x+vec2(-dir.y,dir.x)*corner.y);
            span=len/w;
            uv=vec2(st.x*span+corner.x,corner.y);
            surface.x=8.;
        }
    } else if(mode==4. && q<84) {
        bool flower=q<12;
        vec3 rnd=seed(float(q)+83.);
        float cycle=fract(rnd.x+t*(.19+.11*rnd.y));
        float a=rnd.z*TAU-t*(1.12+.34*rnd.y)+.32*sin(5.*cycle+rnd.x*18.);
        float flutter=t*3.2+rnd.y*31.;
        p=polar(a,(.64+.51*rnd.y+.12*cos(flutter)),2.32*cycle+.04);
        float fade=smoothstep(.0,.14,cycle)*(1.-smoothstep(.73,1.,cycle));
        tint.a*=fade;
        vec2 xy=turn(flutter*(flower?.35:.74))*corner;
        if(flower) {
            surface.x=9.;
            billboard=xy*(.136+.065*rnd.y);
        } else {
            surface.x=10.;
            xy=turn(a*2.+t)*vec2(xy.x*(.65+.34*cos(flutter)),xy.y);
            billboard=xy*(.045+.07*rnd.z);
            tint.rgb=mix(core,edgeColor,.6*rnd.z);
        }
    } else if(mode==5.) {
        vec2 coord=(vec2(q%64,q/64)+st)/vec2(64.,32.);
        float lat=(coord.y-.5)*TAU*.5;
        vec3 n=polar(coord.x*TAU+t*.19,cos(lat),sin(lat));
        p=vec3(0.,1.,0.)+1.13*n;
        localPos=n;
        span=dot(view*n,normalize(-view*(origin+p)));
        uv=coord;
        surface.x=11.;
    } else {
        vec3 rnd=seed(float(q)+21.);
        float cycle=fract(rnd.y+t*(.28+.31*rnd.z));
        float a=TAU*rnd.x+t*(.46+.29*rnd.y);
        float r=(.64+.48*rnd.z);
        float y=.08+cycle*(mode==2.?1.25:2.);
        p=polar(a+.09*sin(t*3.+rnd.z*51.+cycle*4.),r,y);
        float pulse=.5+.5*cos(t*4.+rnd.y*47.);
        tint.a*=smoothstep(.0,.16,cycle)*(1.-smoothstep(.52,1.,cycle))*(.5+.5*pulse);
        tint.rgb=mix(core,edgeColor,rnd.x);
        surface.x=mode==4.?6.:1.;
        billboard=corner*(.027+.089*rnd.z*rnd.z);
    }
    vec3 pos=view*(origin+p);
    pos.xy+=billboard;
    pos*=scale;
    tint.a*=smoothstep(.15,.8,-pos.z);
    gl_Position=ProjMat*vec4(pos,1.);
}
