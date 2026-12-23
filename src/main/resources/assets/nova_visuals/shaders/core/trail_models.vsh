#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform TrailPath {
    vec4 Head, Tail, Motion, Counts;
    vec4 Glints; // first object, spacing, camera fade, quads per object
    uvec4 Wet[2];  // one bit for each knot
    vec4 Knots[256];
    vec4 Frames[256];
};

layout(location=0) out vec3 eyePosition;
layout(location=1) out vec3 eyeNormal;
layout(location=2) out vec4 tint;
layout(location=3) out vec2 uv;
layout(location=4) flat out vec3 material; // style, surface, glow

const float TAU=6.28318530718;
const float CUBES=9., CHAIN=10., ATOM=11., BLADES=12., PLANES=13.;

mat2 rot(float a) {
    float s=sin(a),c=cos(a);
    return mat2(c,s,-s,c);
}
vec2 unit(float a) { return vec2(cos(a),sin(a)); }
vec3 direction(vec3 v,vec3 fallback) {
    return dot(v,v)<1.e-8?fallback:normalize(v);
}
vec3 colorAt(float age) {
    if (Counts.w<.5) return mix(Head.rgb,Tail.rgb,smoothstep(.0,.84,age));
    vec3 rgb=clamp(abs(fract(Motion.w*.145+age*.82+vec3(0.,.667,.333))*6.-3.)-1.,0.,1.);
    return mix(vec3(.18),vec3(1.),rgb*rgb*(3.-2.*rgb));
}

// Which part of the trail is drawn: 1 the knots under water, -1 those above it, 0 all of them.
float share(int knot,float u) {
    float part=TextureMat[3].y;
    if (part==0.) return 1.;
    ivec2 k=min(ivec2(knot,knot+1),int(Counts.x)-1);
    float a=float(Wet[k.x>>7][k.x>>5&3]>>(k.x&31)&1u),b=float(Wet[k.y>>7][k.y>>5&3]>>(k.y&31)&1u);
    float wet=mix(a,b,u);
    return part>0.?wet:1.-wet;
}

// Generate the surface of a tube around an ellipse. Its section is round
// even when the two axes of the link have different lengths.
void tube(int q,vec2 st,int steps,int sides,vec2 axes,float wire,out vec3 p,out vec3 n) {
    float a=TAU*(float(q/sides)+st.x)/float(steps);
    float b=TAU*(float(q%sides)+st.y)/float(sides);
    vec2 u=unit(a);
    n=vec3(normalize(u/axes)*cos(b),sin(b));
    p=vec3(u*axes,0.)+wire*n;
}

void atom(int q,vec2 st,float t,bool emitter,out vec3 p,out vec3 n,out float part) {
    const int orbit=40*8;
    if (!emitter && q<3*orbit) {
        tube(q%orbit,st,40,8,vec2(.93,.40),.043,p,n);
        part=1.;
    } else {
        int ball=emitter?q:(q-3*orbit)/96;
        int face=emitter?0:(q-3*orbit)%96;
        vec2 u=unit(TAU*(float(face/8)+st.x)/12.);
        vec2 v=unit(TAU*((float(face%8)+st.y)/8.-.5)*.5);
        n=emitter?vec3(0.):vec3(u*v.x,v.y);
        if (ball==3) { p=n*.245; part=3.; return; }
        p=n*.116+vec3(unit(t*3.4+float(ball)*2.0944)*vec2(.93,.40),0.);
        q=ball*orbit;
        part=2.;
    }
    float i=float(q/orbit);
    mat2 tilt=rot(.68*(i-1.));
    mat2 turn=rot(i*TAU/6.);
    p.yz=tilt*p.yz; n.yz=tilt*n.yz;
    p.xy=turn*p.xy; n.xy=turn*n.xy;
}

// All six faces share the same rounded boundary. Extra subdivisions
// live only on the bevel, leaving each flat part a single quad.
const float grid[6]=float[6](-1.,-.898,-.76,.76,.898,1.);
void cube(int q,vec2 st,out vec3 p,out vec3 n) {
    int face=q/25,cell=q%25;
    vec2 xy=vec2(grid[cell%5+int(st.x)],grid[cell/5+int(st.y)]);
    vec3 raw=vec3(xy,face%2==0?1.:-1.);
    vec3 inner=clamp(raw,-.76,.76);
    n=normalize(raw-inner);
    p=inner+.24*n;
    uv=xy*.5+.5;
    if(face/2==1) { p=p.zxy; n=n.zxy; }
    if(face/2==2) { p=p.yzx; n=n.yzx; }
}

// Four swept blades, each with a bevelled top, bottom, rim and centre bore.
float bladeRadius(float i) {
    float f=fract(i/8.);
    return .38+.64*(f<.25?f*4.:pow((1.-f)/.75,2.5));
}
void blade(int q,vec2 st,out vec3 p,out vec3 n,out float part) {
    int side=q%4;
    float k=float(q/4)+st.x;
    vec2 radial=unit(TAU*k/32.);
    bool wall=side>=2;
    float across=wall?(side==2?1.:0.):st.y;
    float z=wall?2.*st.y-1.:(side==0?1.:-1.);
    p=vec3(radial*mix(.165,bladeRadius(k),across),z*mix(.118,.035,across));
    // Use the direction of the actual swept edge on the outer wall.
    float j=float(q/4);
    vec2 tangent=bladeRadius(j+1.)*unit(TAU*(j+1.)/32.)-bladeRadius(j)*unit(TAU*j/32.);
    vec2 outward=normalize(vec2(tangent.y,-tangent.x));
    n=wall?vec3(side==2?outward:-radial,0.):normalize(vec3(radial*.24,z));
    uv=vec2(across,k);
    part=wall?1.:0.;
}

// Folded paper, with a deep keel and upturned wing tips. Each half has
// three triangular panels. Collapse the second triangle onto its diagonal.
void plane(int q,vec2 st,out vec3 p,out vec3 n,out float part) {
    float side=q<3?1.:-1.;
    int panel=q%3;
    vec3 nose=vec3(1.,.04,0.);
    vec3 keel=vec3(-.74,-.36,0.);
    vec3 crease=vec3(-.57,.03,.15*side);
    vec3 tip=vec3(-.96,.26,.84*side);
    vec3 fold=mix(nose,tip,.79)+vec3(0.,-.115,0.);
    vec3 a=panel==0?keel:crease;
    vec3 b=panel==0?crease:panel==1?fold:tip;
    vec3 c=panel==2?fold:nose;
    p=mix(mix(c,a,st.x),b,st.y);
    n=normalize(cross(a-c,b-c))*side;
    uv=vec2(p.x,abs(p.z));
    part=float(panel);
}

void main() {
    int index=gl_VertexIndex/4, corner=gl_VertexIndex%4;
    int localQuad=index%int(Glints.w);
    bool emitter=localQuad<int(Counts.z);
    int q=emitter?localQuad:localQuad-int(Counts.z);
    vec2 st=vec2(corner==1||corner==2?1.:0.,
                 corner>=2?1.:0.);
    float id=Glints.x+float(index/int(Glints.w));
    float arc=id*Glints.y;
    int lo=0,hi=int(Counts.x)-1;
    for(int j=0;j<8;j++) {
        int mid=(lo+hi)/2;
        if (Frames[mid].z<arc) lo=mid; else hi=mid;
    }
    float u=clamp((arc-Frames[lo].z)/max(.00001,Frames[hi].z-Frames[lo].z),0.,1.);
    vec4 point=mix(Knots[lo],Knots[hi],u);
    vec3 forward=direction(mix(Frames[lo].xwy,Frames[hi].xwy,u),vec3(1.,0.,0.));
    vec3 side=direction(cross(forward,vec3(0.,1.,0.)),vec3(0.,0.,1.));
    mat3 frame=mat3(forward,cross(side,forward),side);
    float age=point.w, style=Motion.x;
    float head=smoothstep(0.,min(.24,Glints.y),Frames[int(Counts.x)-1].z-arc);
    float size=Motion.y;
    float seed=mod(id,8192.)+31.;
    vec3 rnd=fract(seed*vec3(.75487766,.56984029,.41421356));
    float t=Motion.w*(.85+.35*rnd.y);
    float spin=rnd.x*TAU+t*Motion.z;
    float lift=.08+.58*age;
    vec3 offset=vec3(0.), p,n;
    float part=0., haloRadius=0., power=.23;
    uv=st;
    if (style==CUBES) {
        if (emitter) {
            p=(vec3(q%2,(q/2)%2,q/4)*2.-1.)*.83;
            n=normalize(p);
            haloRadius=1.72;
            power=.16;
        } else cube(q,st,p,n);
        p.xy=rot(spin)*p.xy; n.xy=rot(spin)*n.xy;
        p.xz=rot(spin*.73)*p.xz; n.xz=rot(spin*.73)*n.xz;
        offset.yz=unit(spin*.84)*lift+vec2((rnd.y-.34)*.38,0.);
        size*=.048+.063*rnd.z;
    } else if (style==CHAIN) {
        if (emitter) {
            p=vec3(unit(TAU*float(q)/12.)*vec2(.161,.091),0.);
            n=normalize(p);
            haloRadius=.116;
            power=.20;
        } else tube(q,st,36,12,vec2(.161,.091),.026,p,n);
        float roll=mod(id,2.)*TAU*.25+.61+Motion.z*(.55*arc+.68*Motion.w);
        p.yz=rot(roll)*p.yz; n.yz=rot(roll)*n.yz;
        // Stretch the long axis to keep neighbouring links engaged.
        p.x*=clamp(Glints.y/(.225*size),.65,1.6);
    } else if (style==ATOM) {
        atom(q,st,t+rnd.z*TAU,emitter,p,n,part);
        haloRadius=q==3?.87:.54;
        power=q==3?.48:.38;
        float a=spin*.7;
        p.xz=rot(a)*p.xz; n.xz=rot(a)*n.xz;
        p.xy=rot(a*.6)*p.xy; n.xy=rot(a*.6)*n.xy;
        size*=.24;
        offset.yz=.12*unit(spin);
    } else if (style==BLADES) {
        if (emitter) {
            p=q==4?vec3(0.):vec3(.77*unit((float(q)+.25)*TAU*.25),0.);
            n=vec3(0.,0.,1.);
            haloRadius=q==4?1.02:.65;
            power=.29;
        } else blade(q,st,p,n,part);
        p.xy=rot(spin*4.)*p.xy; n.xy=rot(spin*4.)*n.xy;
        float tilt=.82*sin(spin*.73);
        p.yz=rot(tilt)*p.yz; n.yz=rot(tilt)*n.yz;
        offset.yz=unit(spin)*(.13+.42*age);
        size*=.16+.06*rnd.z;
    } else {
        if (emitter) {
            p=q==0?vec3(.74,.04,0.):q==1?vec3(-.18,0.,0.):vec3(-.75,.2,q==2?.64:-.64);
            n=vec3(0.,1.,0.);
            haloRadius=.89;
        } else plane(q,st,p,n,part);
        float bank=.54*sin(spin)+.58;
        p.yz=rot(bank)*p.yz; n.yz=rot(bank)*n.yz;
        float pitch=.34*sin(2.*spin);
        p.xy=rot(pitch)*p.xy; n.xy=rot(pitch)*n.xy;
        offset.yz=vec2(.125*sin(2.*spin)+age*.45+.087*(mod(id,2.)*2.-1.),(rnd.y-.5)*.38);
        size*=.20;
    }
    mat3 camera=mat3(ModelViewMat);
    vec3 center=camera*(point.xyz+frame*offset*Motion.y);
    eyePosition=center+camera*frame*p*size;
    eyeNormal=camera*frame*n;
    if (emitter) {
        uv=st*2.-1.;
        eyePosition.xy+=uv*haloRadius*size;
        part=-power;
    }
    float fade=share(lo,u)*head*(1.-smoothstep(.12,1.,age))*smoothstep(.12,Glints.z,-center.z);
    tint=vec4(colorAt(age),Head.a*fade);
    material=vec3(style,part,Tail.w);
    gl_Position=ProjMat*vec4(eyePosition,1.);
}
