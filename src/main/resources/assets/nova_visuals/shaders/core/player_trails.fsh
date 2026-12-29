#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;      // [3].x is 1 where the trail flies around a standing player in the Studio, otherwise 0, [3].y see share()
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(std140) uniform TrailPath {
    vec4 Head;     // RGB and opacity
    vec4 Tail;     // RGB and glow
    vec4 Motion;   // style, width, twist, animation phase
    vec4 Counts;   // knots, segments per strand, ribbon quads, rainbow
    vec4 Glints;   // first index, spacing, camera fade distance, divisions per knot
    uvec4 Wet[2];  // one bit for each knot
    vec4 Knots[256]; // camera-relative positions and normalized age
    vec4 Frames[256]; // XY: right or tangent XZ, Z: arc length, W: tangent Y
};

layout(location=0) in vec3 uv;
layout(location=1) in vec4 tint;
layout(location=2) in vec2 light;
layout(location=3) flat in float kind;
layout(location=0) out vec4 fragColor;

// Fraction of a screen pixel inside a strip, including subpixel strips.
// Keep the transition one pixel wide even when the trail fills the screen.
float coverage(float distanceToAxis,float radius,float pixel) {
    return clamp(.5+(radius-distanceToAxis)/pixel,0.,1.)
         - clamp(.5-(radius+distanceToAxis)/pixel,0.,1.);
}

const float VOLT=4., SAKURA=5., ECHO=6., PRISM=7., LUNA=8., RIFT=14., BUBBLES=15., FERROFLUID=16., RIFT_SHARD=17.;
float edge(float sd) {
    return clamp(.5-sd/max(fwidth(sd),.00001),0.,1.);
}

// Linear pieces keep the lightning angular. Animate their endpoints
// continuously, without picking a new set of random points every frame.
float zig(float x,float t) {
    vec2 k=mod(floor(x)+vec2(0.,1.),4096.);
    vec2 n=sin(t+6.283185*fract(k*fract(k*.1031+.371)*17.17));
    return mix(n.x,n.y,fract(x));
}
vec4 bolt() {
    float x=uv.x,t=light.y;
    float axis=.29*zig(x*2.9,t)+.137*zig(x*8.7,-t*1.13)+.061*zig(x*23.,t*2.1);
    float y=uv.y-axis*(.54+.43*uv.z);
    float phase=fract(x*.87);
    float fork=y-.46*sin(phase*3.14159)*zig(5.*x,t*.7);
    float strength=1.-smoothstep(.45,1.,phase);
    float mainLine=coverage(abs(y),.033,max(fwidth(y),.0001));
    float branch=coverage(abs(fork),.018,max(fwidth(fork),.0001))*strength;
    float pulse=.73+.27*cos(9.*x-t*3.);
    float halo=.68*exp2(-abs(y)*9.)+.36*exp2(-abs(fork)*16.)*strength;
    float core=max(mainLine,branch);
    float a=mix(min(.88,halo*light.x)*pulse,1.,core);
    return vec4(mix(tint.rgb,vec3(1.),.89*core),tint.a*a*(1.-smoothstep(.82,1.,abs(uv.y))));
}

vec4 motif() {
    vec2 p=uv.xy;
    float r=length(p),sd,shine;
    vec3 ink=tint.rgb;
    if (kind==SAKURA) {
        // Slightly folded petal with a notched tip and a fine vein.
        float x=p.x+.11*(1.-p.y*p.y)*sin(light.y);
        vec2 q=vec2(x*(1.64-.52*p.y),p.y+.24*exp2(-abs(x)*15.));
        sd=length(q)-.77;
        float vein=exp2(-abs(x)*33.)*(1.-smoothstep(.1,.64,p.y));
        shine=clamp(.24+.45*p.y+.26*x+.38*vein+.24*exp2(-abs(sd)*14.),.0,.94);
        ink*=.79+.21*smoothstep(-.4,.2,x);
    } else if (kind==ECHO) {
        float angle=atan(p.y,p.x+.000001)-light.y;
        float ring=abs(r-.67)-.028;
        float orbit=max(abs(r-.83)-.017,-.25*cos(3.*angle));
        sd=min(ring,orbit);
        shine=.48+.4*cos(angle*2.);
    } else if (kind==PRISM) {
        // Project a six-sided rotating bipyramid into its local diamond.
        float waist=.075+.105*sin(light.y);
        float h=(p.y-waist)/(p.y>waist?.88-waist:.88+waist);
        float x=p.x/(.445*max(.01,1.-abs(h)));
        sd=abs(p.x)+.445*(abs(h)-1.);
        float angle=asin(clamp(x,-1.,1.));
        float cell=(angle-light.y)*.95493;
        float seamIndex=floor(cell+.5);
        float facet=seamIndex*1.047198+light.y+mix(2.5,.8,edge(-h));
        float blend=clamp(.5+(cell-seamIndex)/max(.001,fwidth(cell)),0.,1.);
        float diffuse=.5+.5*mix(cos(facet-.523599),cos(facet+.523599),blend);
        float rim=1.-smoothstep(.0,.042,abs(sd));
        float seam=1.-smoothstep(.0,.05,abs(h));
        ink*=.38+.62*diffuse;
        shine=.66*pow(diffuse,5.)+.30*rim+.24*seam;
    } else {
        // Mirrored upper and lower butterfly wings with scalloped margins,
        // dark veins, luminous spots and a central body.
        p.x=abs(p.x);
        vec2 a=p-vec2(.425,.302), b=p-vec2(.336,-.238);
        float upper=length(vec2(a.x+a.y,a.y-a.x)*vec2(1.32,2.43))-1.;
        float lower=length(vec2(b.x-b.y,b.x+b.y)*vec2(1.91,2.52))-1.;
        float theta=atan(p.y,p.x+.001);
        float wing=.31*min(upper,lower)+.016*sin(21.*theta);
        float trunk=length(vec2(5.7*p.x,p.y))-.32;
        sd=min(wing,trunk);
        // Fade detail below a pixel instead of leaving isolated dark dots
        // as the projected wing narrows during a flap.
        float px=max(length(dFdx(uv.xy)),length(dFdy(uv.xy)));
        float vein=abs(sin(6.*theta+.9*r))*r/6.;
        float lines=coverage(vein,.012,max(.001,px))*smoothstep(.18,.48,r);
        float dotDist=length(vec2(wing+.093,.18*sin(10.*theta)));
        float dots=edge(dotDist-.039)*smoothstep(.32,.57,r);
        float border=smoothstep(-.096,-.03,wing);
        ink*=1.-.45*max(border,lines);
        shine=clamp(.7*dots+.57*exp2(-r*r*5.)+.18*uv.z+.23*max(0.,p.y),0.,1.);
    }
    float mask=edge(sd);
    float halo=.32*light.x*exp2(-max(0.,sd)*13.)*(1.-smoothstep(.87,1.,max(abs(p.x),abs(p.y))));
    vec3 color=mix(ink,vec3(1.),min(.94,shine)*mask);
    return vec4(color,tint.a*mix(halo,1.,mask));
}

vec3 far(vec2 cell) {
    vec3 h=fract(cell.xyx*vec3(.1031,.1030,.0973));
    h+=dot(h,h.yzx+33.33);
    return fract((h.xxy+h.yzz)*h.zyx);
}
/** What is seen through the cut: a dark sky with stars that stay in their places while the player runs on. */
vec3 beyond(float t) {
    vec2 p=gl_FragCoord.xy/17.;
    vec3 h=far(floor(p));
    float d=length(fract(p)-.3-.4*h.xy)*17.;
    float star=step(.62,h.z)*(1.-smoothstep(.5,1.9,d))*(.6+.4*sin(t*1.6+h.x*40.));
    return vec3(.012,.006,.030)+tint.rgb*.10+mix(tint.rgb,vec3(1.),.7)*star;
}
vec4 rift() {
    float x=uv.x*2.1,t=light.y,y=uv.y,open=uv.z;
    // Two calm lips. Each has its own wave, and the cut gets wider and thinner on its way.
    float wide=.30+.085*sin(x*1.35-t*.7)+.05*sin(x*3.1+t*.9);
    wide*=open;
    float sway=.075*sin(x*1.9+t*.6)+.035*sin(x*5.3-t);
    y-=sway;
    float above=y-wide-.030*open*sin(x*6.7+t*1.7),below=-y-wide-.030*open*sin(x*7.9-t*1.4);
    float sd=max(above,below),px=max(1.e-5,1.12*length(vec2(dFdx(uv.y),dFdy(uv.y))));
    float hole=clamp(.5-sd/px,0.,1.);
    float line=coverage(abs(sd),.026,px);
    // A thin thread floats outside of every lip and breaks off now and then.
    float thread=coverage(abs(sd-.115-.045*sin(x*4.3-t*1.2+(y>0.?0.:2.4))),.011,px)*smoothstep(-.25,.35,sin(x*2.7+t*.8+(y>0.?0.:3.)))*open;
    float pulse=pow(.5+.5*sin(x*3.-t*2.8),6.);
    float halo=(.50*exp2(-max(0.,sd)*15.)+.16*exp2(-max(0.,sd)*5.))*light.x*(1.-smoothstep(.72,1.,abs(uv.y)));
    vec3 inside=beyond(t)+tint.rgb*light.x*(.62*exp2(sd*16.)+.22*pulse*exp2(sd*7.));
    vec3 color=mix(tint.rgb,inside,hole);
    color=mix(color,mix(tint.rgb,vec3(1.),.55+.35*pulse),max(line,thread*.75));
    float a=max(max(hole*.93,line),max(thread*.70,halo));
    return vec4(color,tint.a*a);
}
/** A small crystal that came loose: dark inside, with a bright edge and a line down the middle. */
vec4 riftShard() {
    vec2 p=abs(uv.xy);
    float sd=(p.x+p.y-.80)*.7071,px=max(fwidth(sd),.002);
    float body=clamp(.5-sd/px,0.,1.),line=coverage(abs(sd),.050,px),ridge=coverage(p.y,.030,max(fwidth(uv.y),.002))*body;
    float halo=.40*exp2(-max(0.,sd)*11.)*light.x*(1.-smoothstep(.8,1.,max(p.x,p.y)));
    float flash=pow(.5+.5*sin(light.y*2.),4.);
    vec3 color=mix(tint.rgb,vec3(.016,.009,.036)+tint.rgb*(.18+.45*flash),body);
    color=mix(color,mix(tint.rgb,vec3(1.),.6+.3*flash),max(line,ridge*.6));
    return vec4(color,tint.a*max(max(body*.88,line),halo));
}
vec3 colorAt(float age) {
    if (Counts.w<.5) return mix(Head.rgb,Tail.rgb,smoothstep(.0,.84,age));
    vec3 rgb=clamp(abs(fract(Motion.w*.145+age*.82+vec3(0.,.667,.333))*6.-3.)-1.,0.,1.);
    return mix(vec3(.18),vec3(1.),rgb*rgb*(3.-2.*rgb));
}

// A rotating field raises tapered peaks along the twelve vertices of an
// icosahedron. Fold into one octant to find the nearest pole in three dots.
vec4 magneticShell(vec3 diff,float r,float seed) {
    float len=max(length(diff),.00001);
    vec3 n=diff/len;
    float t=Motion.w*1.9+seed;
    float angle=seed+.34*sin(t)*Motion.z;
    float c=cos(angle),s=sin(angle);
    mat2 spin=mat2(c,s,-s,c);
    vec3 local=n;
    local.xz=spin*n.xz;
    const vec3 pole=vec3(0.,.5257311,.8506508);
    vec3 a=abs(local),axis=pole;
    if (dot(a,pole.yzx)>dot(a,axis)) axis=pole.yzx;
    if (dot(a,pole.zxy)>dot(a,axis)) axis=pole.zxy;
    axis*=sign(local);
    float h=max(.001,dot(local,axis));
    axis.xz=transpose(spin)*axis.xz;
    float pulse=.5+.5*sin(t*1.7+dot(axis,vec3(2.,3.,1.)));
    float height=.25+.49*pulse;
    float peak=height*pow(h,32.);
    vec3 grad=n-(axis-h*n)*(32.*peak*r/(h*len));
    return vec4(grad,len-r*(1.+peak));
}

// Travelling lobes in each drop's local space. The three orthogonal
// waves displace the shell by at most 21% of its radius. Their analytic
// gradient carries the reflection continuously over the changing shape.
vec4 shell(vec3 diff,float r,float seed) {
    if (kind==FERROFLUID) return magneticShell(diff,r,seed);
    const mat3 basis=mat3(vec3(.8,.6,0.),vec3(-.48,.64,.6),vec3(.36,-.48,.8));
    const vec3 freq=vec3(3.2,4.4,6.1),amp=vec3(.098,.071,.041);
    vec3 phase=vec3(seed,-seed,seed)+Motion.w*vec3(3.6,-2.8,4.3);
    vec3 q=(diff*basis)*(freq/max(.0001,r))+phase;
    float len=length(diff);
    vec3 grad=diff/max(len,.00001)-basis*(amp*freq*cos(q));
    return vec4(grad,len-r*(1.+dot(amp,sin(q))));
}

// Trace the smooth union once per ray, not once per overlapping shell.
// Work in units of the width slider so a narrow trail still forms necks.
vec4 liquidSurface() {
    bool iron=kind==FERROFLUID;
    float extent=iron?1.75:1.21;
    bool ortho=ProjMat[3].w==1.;
    mat3 camera=mat3(ModelViewMat);
    vec3 origin=ortho?transpose(camera)*uv:vec3(0.);
    vec3 ray=normalize(transpose(camera)*(ortho?vec3(0.,0.,-1.):uv));
    float scale=Motion.y;
    const int MAX_NEAR=12;
    vec4 balls[MAX_NEAR];
    int ids[MAX_NEAR];
    int count=0,owner=-1;
    float start=1.e7,finish=0.;
    int own=int(tint.a+.5);
    // Reject empty corners of the proxy before looking up the rest of the trail.
    vec3 delta=(Knots[own].xyz-origin)/scale;
    float bound=extent*Knots[own].w/scale+.18;
    vec3 lateral=delta-ray*dot(ray,delta);
    float ownH=bound*bound-dot(lateral,lateral);
    if (ownH<=0.) discard;
    float ownStart=dot(ray,delta)-sqrt(ownH);
    for (int i=0;i<int(Counts.x);i++) {
        vec4 b=Knots[i];
        if (b.w<=0.) continue;
        b.xyz=(b.xyz-origin)/scale;
        b.w/=scale;
        float mid=dot(ray,b.xyz),r=extent*b.w+.18;
        vec3 side=b.xyz-ray*mid;
        float h=r*r-dot(side,side);
        if (h<=0. || mid+r<=0.) continue;
        float entry=mid-sqrt(h);
        if (entry<ownStart-.0001) discard;
        if (entry<start) { start=entry; owner=i; }
        finish=max(finish,mid+sqrt(h));
        // Keep the nearest contributors when looking down a long, dense trail.
        int slot=count;
        if (count==MAX_NEAR) {
            slot=0;
            for (int j=1;j<MAX_NEAR;j++)
                if (dot(ray,balls[j].xyz)>dot(ray,balls[slot].xyz)) slot=j;
            if (mid>=dot(ray,balls[slot].xyz)) continue;
        } else count++;
        balls[slot]=b;
        ids[slot]=i;
    }
    if (owner!=own || count==0) discard;
    float travel=max(start,.01),d=0.;
    vec3 normal=vec3(0.),material=vec3(0.);
    // The polynomial smooth minimum has compact support. Its derivative
    // blends both surface normals with the same weights as the material.
    for (int stepIndex=0;stepIndex<(iron?76:44);stepIndex++) {
        vec3 p=ray*travel;
        // Start on a real sphere. Mixing from a large sentinel loses the
        // small distance to the surface on drivers that fuse mix into an FMA.
        vec4 first=shell(p-balls[0].xyz,balls[0].w,Frames[ids[0]].w);
        d=first.w;
        normal=first.xyz;
        material=Frames[ids[0]].xyz;
        float softness=min(.18,balls[0].w*1.6);
        for (int j=1;j<count;j++) {
            vec4 ball=balls[j];
            vec3 diff=p-ball.xyz;
            float k=min(softness,ball.w*1.6);
            if (length(diff)-extent*ball.w>d+k) continue;
            vec4 field=shell(diff,ball.w,Frames[ids[j]].w);
            float sd=field.w;
            float w=clamp(.5+.5*(d-sd)/k,0.,1.);
            if (w<=0.) continue;
            d=mix(d,sd,w)-k*w*(1.-w);
            softness=mix(softness,min(.18,ball.w*1.6),w);
            normal=mix(normal,field.xyz,w);
            material=mix(material,Frames[ids[j]].xyz,w);
        }
        if (d<.0008) break;
        // Narrow magnetic peaks have steeper sides than the liquid waves.
        travel+=d*(iron?.34:.66);
        if (travel>finish) discard;
    }
    if (d>=.0008 || travel<.01) discard;
    vec3 hit=camera*(origin+ray*(scale*travel));
    vec4 clip=ProjMat*vec4(hit,1.);
    float depth=clip.z/clip.w;
    gl_FragDepth=clamp(Glints.x>1.5?.5*depth+.5:depth,0.,1.);
    vec3 n=normalize(camera*normal);
    float z=clamp(-dot(normalize(normal),ray),0.,1.);
    float part=light.y==0.?1.:light.y>0.?material.y:1.-material.y;
    float alpha=Head.a*part*material.z*smoothstep(.12,.52,-hit.z);
    if (iron) {
        vec3 dye=colorAt(material.x);
        vec3 ref=reflect(normalize(camera*ray),n);
        float fresnel=pow(1.-z,3.);
        // Broad sky reflection and two narrow light strips on black metal.
        float sky=smoothstep(.02,.85,ref.y);
        float key=dot(ref,vec3(.36,.8,-.48))-.54;
        float strip=exp2(-170.*key*key);
        float band=exp2(-95.*(ref.y+.44)*(ref.y+.44));
        float highlight=pow(max(0.,dot(ref,normalize(vec3(-.6,.7,.42)))),24.);
        vec3 metal=vec3(.012,.013,.024)+dye*(.045+.15*sky);
        metal+=mix(dye,vec3(1.),.67)*(.62*strip+.85*highlight);
        metal+=dye*(.15+.72*light.x)*(band*.64+fresnel*1.28);
        return vec4(metal,alpha);
    }
    float rim=pow(1.-z,2.4);
    float sky=smoothstep(-.35,.96,n.y-.36*n.x);
    float glint=pow(max(0.,dot(n,normalize(vec3(-.44,.78,.39)))),18.);
    float film=.045+.105*sky+.24*pow(1.-z,1.4);
    float edge=1.-smoothstep(.08,.455,z);
    float shine=min(1.,edge*.78+light.x*(.68*glint+rim*.48+.28*sky*sky));
    vec3 color=mix(colorAt(material.x),vec3(1.),.14+.79*shine);
    return vec4(color,alpha*min(1.,film+shine));
}
void main() {
    gl_FragDepth=gl_FragCoord.z;
    if (kind==BUBBLES || kind==FERROFLUID) { fragColor=liquidSurface(); return; }
    if (kind==VOLT) { fragColor=bolt(); return; }
    if (kind==RIFT) { fragColor=rift(); return; }
    if (kind==RIFT_SHARD) { fragColor=riftShard(); return; }
    if (kind>=SAKURA) { fragColor=motif(); return; }
    float glow=light.x;
    float core,body,halo,highlight;
    if (kind==2.) {
        vec2 p=abs(uv.xy);
        float d=length(p);
        float pixel=max(1.e-5,1.12*max(length(dFdx(uv.xy)),length(dFdy(uv.xy))));
        float disk=coverage(d,.155,pixel);
        // Four pointed rays. Convert the implicit curve to a local signed
        // distance so even the very fine tips have a clean silhouette.
        float star=(p.x+p.y+13.*p.x*p.y-.58)/length(1.+13.*p);
        float rays=clamp(.5-star/pixel,0.,1.)*min(1.,.36/pixel);
        core=mix(disk,rays,smoothstep(.28,.72,light.y));
        body=0.;
        highlight=.4+.6*exp2(-d*d*48.);
        halo=(.34*exp2(-d*d*9.)+.24*exp2(-d*d*36.))*(1.-smoothstep(.72,1.,d));
    } else {
        float d=abs(uv.y);
        float pixel=max(1.e-5,1.12*length(vec2(dFdx(uv.y),dFdy(uv.y))));
        if (kind<.5) {
            float rail=abs(d-.39);
            float flow=.5+.5*sin(uv.x*8.-light.y+uv.y*3.);
            core=coverage(rail,.026,pixel);
            body=coverage(d,.39,pixel)*(.41+.15*flow);
            highlight=.54+.3*coverage(rail,.008,pixel);
            halo=.28*exp2(-rail*rail*46.)+.12*exp2(-rail*rail*15.);
        } else {
            core=coverage(d,.117,pixel);
            body=.34*exp2(-d*d*16.);
            highlight=.46+.42*coverage(d,.044,pixel);
            halo=.48*exp2(-d*d*6.);
        }
        halo*=1.-smoothstep(.77,1.,abs(uv.z));
    }
    // Composite the core over the glow, keeping its edge distinct at high glow.
    float base=mix(body,1.,min(.8,glow*halo));
    float alpha=mix(base,1.,core);
    float white=min(.92,glow*highlight)*core/max(alpha,1.e-5);
    fragColor=vec4(mix(tint.rgb,vec3(1.),white),tint.a*alpha);
}
