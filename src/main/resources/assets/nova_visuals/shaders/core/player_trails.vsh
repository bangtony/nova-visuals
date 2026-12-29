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

layout(location=0) out vec3 uv;
layout(location=1) out vec4 tint;
layout(location=2) out vec2 light;
layout(location=3) flat out float kind;

const float rails[7]=float[7](-1.,-.49,-.30,0.,.30,.49,1.);
const float PI=3.14159265;
const float VOLT=4., SAKURA=5., ECHO=6., PRISM=7., LUNA=8., RIFT=14., BUBBLES=15., FERROFLUID=16., RIFT_SHARD=17.;
mat2 rotate2(float angle) {
    float c=cos(angle),s=sin(angle);
    return mat2(c,s,-s,c);
}
vec3 hash3(float x) {
    vec3 p=fract(x*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.xxy+p.yzz)*p.zyx);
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

// Uniform cubic B-spline with extrapolated ends. Nonnegative weights
// preserve the order of the knots and keep curvature continuous.
vec4 curve(float cursor,float strand,out vec4 basis) {
    int last=int(Counts.x)-1;
    int i=min(int(cursor),last-1);
    float u=cursor-float(i);
    vec4 b=Knots[i], c=Knots[i+1];
    vec4 a=i>0?Knots[i-1]:2.*b-c;
    vec4 d=i+2<=last?Knots[i+2]:2.*c-b;
    float v=1.-u;
    float wa=v*v*v/6.,wd=u*u*u/6.;
    vec4 samplePoint=mix(b,c,u)+wa*(a-2.*b+c)+wd*(b-2.*c+d);
    vec3 p=samplePoint.xyz;
    float age=samplePoint.w;
    vec4 f=Frames[i],g=Frames[i+1];
    basis=mix(f,g,u);
    if (i>0) basis+=wa*(Frames[i-1]-2.*f+g);
    if (i+2<=last) basis+=wd*(f-2.*g+Frames[i+2]);
    float distanceAlong=basis.z;
    vec3 right=vec3(basis.x,0.,basis.y);
    float fromTip=Frames[last].z-distanceAlong;
    float open=smoothstep(0.,.48,fromTip)*(1.-.78*age*age)*Motion.y;
    float phase=distanceAlong*Motion.z;
    if (Motion.x<.5) {
        p.y+=.04*open*sin(phase*3.0-Motion.w*2.85);
    } else if (Motion.x<1.5) {
        float angle=phase*4.1+strand*PI-Motion.w*3.15;
        p+=.295*open*(right*cos(angle)+vec3(0.,sin(angle),0.));
    } else if (Motion.x==3.) {
        float angle=phase*3.0+strand*2.094395-Motion.w*3.5;
        p+=open*(.19*right*cos(angle*.72)+vec3(0.,.31*sin(angle),0.));
    }
    return vec4(mat3(ModelViewMat)*p,age);
}

void main() {
    int quad=gl_VertexIndex/4;
    int corner=gl_VertexIndex%4;
    vec2 signXY=vec2(corner==1||corner==2 ? 1. : -1.,
                     corner>=2 ? 1. : -1.);
    if (Motion.x==BUBBLES || Motion.x==FERROFLUID) {
        // Conservative projection of the volume. Render at a common plane
        // so overlapping quads produce identical eye rays.
        vec4 ball=Knots[quad];
        vec3 c=mat3(ModelViewMat)*ball.xyz;
        float r=(Motion.x==FERROFLUID?1.77:1.22)*ball.w+.19*Motion.y;
        kind=Motion.x;
        light=vec2(Tail.w,TextureMat[3].y);
        tint=vec4(0.,0.,0.,float(quad));
        if (ProjMat[3].w==1.) uv=vec3(c.xy+signXY*r,0.);
        else {
            vec2 cornerXY=c.xy+signXY*r;
            vec2 depth=max(vec2(.001),-c.z-signXY*sign(cornerXY)*r);
            uv=vec3(cornerXY/depth,-1.);
        }
        gl_Position=c.z>r || ball.w<=0.?vec4(2.,2.,2.,1.):ProjMat*vec4(uv,1.);
        return;
    }
    float age;
    vec3 view;
    float strength=1.,part=1.;
    if (quad<int(Counts.z)) {
        int slices=Motion.x<.5?6:2;
        int strand=(quad/slices)/int(Counts.y);
        int segment=(quad/slices)%int(Counts.y);
        int edge=quad%slices+(signXY.y>0.?1:0);
        float across=slices==6?rails[edge]:float(edge-1);
        float k=(float(segment)+.5*(signXY.x+1.))/Glints.w;
        vec4 basis,unused;
        vec4 center=curve(k,float(strand),basis);
        age=center.w;
        view=center.xyz;
        float width=Motion.x==RIFT?.48:Motion.x==VOLT?.32:Motion.x<.5?.39:(Motion.x<1.5?.158:.128);
        // Measure width perpendicular to the projected centreline, including
        // vertical movement. The perspective divide matters on steep jumps.
        float halfWidth=width*Motion.y*(1.-.68*smoothstep(.70,1.,age));
        // A trail that nobody drags along has a round head of its own.
        float flight=TextureMat[3].x,nose=clamp(age/.13,0.,1.);
        halfWidth*=mix(1.,sqrt(nose*(2.-nose)),flight);
        int last=int(Counts.x)-1;
        int knot=min(int(k),last-1);
        if (flight>.5 && (Motion.x<.5 || Motion.x==VOLT || Motion.x==RIFT)) {
            // A hoop seen from the side has no room for the inside rail of a flat ribbon. This one stands upright
            // and leans out a little. On the way between the two it gets as thin as a line.
            vec3 along=normalize(basis.xwy),outside=normalize(vec3(-along.z,0.,along.x));
            vec3 upright=normalize(cross(outside,along)+.32*outside);
            view+=mat3(ModelViewMat)*upright*(halfWidth*across*(2.*flight-1.));
            uv=vec3(basis.z,across,across);
        } else if (Motion.x<.5 || Motion.x==VOLT || Motion.x==RIFT) {
            halfWidth*=1.-2.*flight;
            vec3 heading=mat3(ModelViewMat)*basis.xwy;
            // Project the filtered tangent at this exact point on the path.
            // At high slopes a slight upright bias keeps the inside rail
            // from folding. Compensate for the angle in screen space.
            vec2 dir=heading.xy*(-view.z)+view.xy*heading.z;
            vec2 axis=vec2(-dir.y*.82,dir.x);
            vec2 normal=dot(axis,axis)>1.e-10?normalize(axis):vec2(1.,0.);
            float cosine=abs(dot(normal,vec2(-dir.y,dir.x)))/max(length(dir),1.e-6);
            view.xy+=normal*(halfWidth*across/max(.96,cosine));
            uv=vec3(basis.z,across,across);
        } else {
            // Interpolate the footprint too, otherwise consecutive spans can
            // choose different normals at a knot when the frame rate changes.
            int lo=max(0,knot-1),hi=min(last,knot+2);
            float stepA=(Frames[knot+1].z-Frames[lo].z)/float(knot+1-lo);
            float stepB=(Frames[hi].z-Frames[knot].z)/float(hi-knot);
            float stepLength=mix(stepA,stepB,k-float(knot));
            float reach=.08;
            float span=clamp(reach/max(.001,stepLength),.09,3.);
            vec3 left=curve(max(0.,k-span),float(strand),unused).xyz;
            vec3 right=curve(min(Counts.x-1.,k+span),float(strand),unused).xyz;
            vec2 incoming=view.xy-left.xy*(view.z/min(-.01,left.z));
            vec2 outgoing=right.xy*(view.z/min(-.01,right.z))-view.xy;
            vec2 tangent=incoming+outgoing;
            vec2 normal=dot(tangent,tangent)>1.e-10?normalize(vec2(-tangent.y,tangent.x)):vec2(1.,0.);
            // A tight turn may have less space than the glow extends. Trim only
            // the redundant outer mesh and interpolate the distance in the same
            // units as the straight section, keeping both luminous rails in place.
            float chord=length(incoming)*length(outgoing)*length(tangent);
            float curvature=2.*(incoming.x*outgoing.y-incoming.y*outgoing.x)/max(1.e-8,chord);
            float bend=max(0.,halfWidth*across*curvature);
            float extent=inversesqrt(1.+1.45*bend*bend);
            float lateral=across*extent;
            view.xy+=normal*halfWidth*lateral;
            uv=vec3(basis.z,across*max(extent,.71),across);
        }
        kind=Motion.x;
        light=vec2(Tail.w,Motion.w*4.6);
        if (kind==VOLT) {
            uv.x*=.24/Glints.y;
            light.y=Motion.w*3.7;
            uv.z=Motion.z;
        } else if (kind==RIFT) {
            light.y=Motion.w*2.4;
            // The lips meet at both ends of the cut.
            float first=basis.z-Frames[0].z,last2=Frames[int(Counts.x)-1].z-basis.z;
            uv.z=sqrt(smoothstep(0.,.55,last2))*sqrt(smoothstep(0.,.55,first))*(1.-smoothstep(.55,1.,age));
        }
        // Feather the open ends even before the first knot has aged.
        float lengthSoFar=Frames[int(Counts.x)-1].z-Frames[0].z;
        float tail=smoothstep(0.,clamp(lengthSoFar*.45,.02,.68),basis.z-Frames[0].z);
        float tip=smoothstep(0.,.075,Frames[int(Counts.x)-1].z-basis.z);
        strength=tail*tip*(strand==0?1.:.84)*share(knot,k-float(knot));
    } else {
        int sampleQuad=quad-int(Counts.z);
        float id=Glints.x+float(sampleQuad);
        float arc=id*Glints.y;
        int lo=0,hi=int(Counts.x)-1;
        for (int j=0;j<8;j++) {
            int mid=(lo+hi)/2;
            if (Frames[mid].z<arc) lo=mid; else hi=mid;
        }
        float u=clamp((arc-Frames[lo].z)/max(.00001,Frames[hi].z-Frames[lo].z),0.,1.);
        vec4 point=mix(Knots[lo],Knots[hi],u);
        age=point.w;
        part=share(lo,u);
        vec3 rnd=hash3(id+14.);
        float pulse=.5+.5*cos(Motion.w*(3.+rnd.y*3.)+rnd.z*6.28318);
        if (Motion.x<SAKURA) {
            float angle=rnd.y*6.28318+(Motion.w*.87+age*2.5)*Motion.z;
            float spread=(.17+age*.85)*(.3+.72*rnd.x)*Motion.y;
            if (Motion.x!=2.) spread*=.65;
            point.xyz+=spread*vec3(cos(angle),sin(angle)+.48,rnd.z-.5);
            view=mat3(ModelViewMat)*point.xyz;
            float radius=(.055+.12*rnd.z)*(.7+.47*pulse)*Motion.y;
            if (Motion.x!=2.) radius*=.61;
            view.xy+=signXY*radius;
            uv=vec3(signXY,0.);
            strength=.72+.28*pulse;
            kind=2.;
            light=vec2(Tail.w,rnd.x);
        } else {
            // Keep the seed tied to the distance travelled so old particles
            // don't change shape when a new knot enters the history.
            kind=Motion.x;
            float t=Motion.w*(.8+.45*rnd.x);
            float spin=2.*PI*rnd.y+t*Motion.z;
            float size=Motion.y;
            float travel=smoothstep(0.,.42,Frames[int(Counts.x)-1].z-arc);
            float spread=size*(.14+.48*age)*(.35+.65*travel);
            vec2 plane=signXY;
            float radius;
            float rotation=0.;
            light=vec2(Tail.w,spin);
            uv=vec3(signXY,rnd.z);
            strength=smoothstep(0.,.10,Frames[int(Counts.x)-1].z-arc);
            if (kind==ECHO) {
                vec3 axis=mat3(ModelViewMat)*mix(Frames[lo].xwy,Frames[hi].xwy,u);
                vec3 center=mat3(ModelViewMat)*point.xyz;
                vec2 dir=axis.xy*(-center.z)+center.xy*axis.z;
                if (dot(dir,dir)>1.e-7) rotation=atan(dir.y,dir.x);
                float facing=abs(dot(axis,center))/max(.001,length(axis)*length(center));
                plane.x*=mix(.30,1.,clamp(facing,0.,1.));
                radius=size*(.15+.28*sqrt(age)+.07*travel+.025*sin(4.*Motion.w-arc*3.));
                light.y=Motion.w*2.6-arc*2.*Motion.z;
            } else if (kind==SAKURA) {
                point.xyz+=spread*vec3(sin(spin),rnd.x*2.-.45+.45*sin(2.*spin),cos(spin));
                point.y-=age*age*1.2;
                rotation=1.8*spin+.45*sin(3.*t);
                plane.x*=.36+.64*abs(cos(spin*1.7));
                radius=size*(.048+.075*rnd.z);
            } else if (kind==PRISM) {
                point.xyz+=spread*vec3(cos(spin),1.65*(rnd.y-.5)+.42*sin(spin*2.),sin(spin));
                rotation=.85*sin(spin)+.36;
                radius=size*(.068+.122*rnd.z);
                light.y=spin*2.5;
            } else if (kind==RIFT) {
                // Detached sharp fracture slivers peeling off along the fault path.
                vec3 axis=mat3(ModelViewMat)*mix(Frames[lo].xwy,Frames[hi].xwy,u);
                vec3 center=mat3(ModelViewMat)*point.xyz;
                vec2 dir=axis.xy*(-center.z)+center.xy*axis.z;
                if (dot(dir,dir)>1.e-7) rotation=atan(dir.y,dir.x);
                rotation+=(rnd.y-.5)*.9+.35*sin(spin);
                point.xyz+=spread*vec3(cos(spin)*.8,1.55*(rnd.x-.5)+.35*sin(spin*2.),sin(spin)*.8);
                plane.y*=.30+.14*rnd.z;
                radius=size*(.055+.095*rnd.z*rnd.z)*(.85+.25*pulse);
                light.y=Motion.w*2.4+rnd.z*6.28318;
                uv.z=rnd.z;
                kind=RIFT_SHARD;
            } else {
                point.xyz+=spread*vec3(cos(spin),2.*rnd.x-.5+.55*sin(2.7*spin),sin(spin));
                point.y+=.55*age+.06*sin(6.*t);
                float flap=.5+.5*sin(12.*t+6.28*rnd.y);
                plane.x*=.32+.68*flap;
                plane.y+=.26*(1.-flap);
                rotation=.6*sin(spin*1.7);
                radius=size*(.104+.085*rnd.z);
                uv.z=flap;
            }
            view=mat3(ModelViewMat)*point.xyz;
            view.xy+=rotate2(rotation)*plane*radius;
        }
    }
    float fade=part*(1.-smoothstep(.10,1.,age))*smoothstep(.12,Glints.z,-view.z);
    tint=vec4(colorAt(age),strength*Head.a*fade);
    gl_Position=ProjMat*vec4(view,1.);
}
