#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};

// Skin-pixel coordinates: x right (+), y up (feet = 0, shoulders = 24), z backward (away from back = +).
layout(location=0) out vec2 capeUv;
layout(location=1) out vec3 seen;
layout(location=2) out vec3 normalView;
layout(location=3) flat out float faceSide;
layout(location=4) out vec2 lamp;
layout(location=5) out float ridge;  // 0 in the depth of a fold, 1 on its back

// The points of the cloth in rows from the shoulders down, see Cloth.java.
const int CX=9, CY=11;
layout(std140) uniform Cloth { vec4 node[CX*CY]; };

// The mesh through them is 48 quads wide and 36 quads tall, on both sides and with its edges. Quads next to each other share their
// corners, see CapeRenderer.mesh: the outer side row by row, the inner one, then pairs from the inner to the outer side along the left,
// the right, the upper and the lower edge.
const int NX=49, NY=37;
const int SIDE=NX*NY;
// Real cloth is thin. The fragment shader shows each side only from its own side, so the two never fight.
const float THICK=0.07;

// TextureMat[0] = (base.rgb, style)
// TextureMat[1] = (primary.rgb, glow)
// TextureMat[2] = (highlight.rgb, hue_or_neg1)
// TextureMat[3] = (shine, hurt, light_packed, time)
// ColorModulator.x = how deep the folds are

// A curve through four points, and its direction.
vec4 curve(float t) { return 0.5*vec4(t*(-1.+t*(2.-t)), 2.+t*t*(3.*t-5.), t*(1.+t*(4.-3.*t)), t*t*(t-1.)); }
vec4 slope(float t) { return 0.5*vec4(-1.+t*(4.-3.*t), t*(9.*t-10.), 1.+t*(8.-9.*t), t*(3.*t-2.)); }

// Beyond an edge the cloth goes on straight.
vec3 row(int x, int y) {
    if (x<0) return 2.*node[y*CX].xyz-node[y*CX+1].xyz;
    if (x>=CX) return 2.*node[y*CX+CX-1].xyz-node[y*CX+CX-2].xyz;
    return node[y*CX+x].xyz;
}
vec3 point(int x, int y) {
    if (y<0) return 2.*row(x,0)-row(x,1);
    if (y>=CY) return 2.*row(x,CY-1)-row(x,CY-2);
    return row(x,y);
}
// The folds between the points of the net. Each one has its own place, width and way: some begin at the shoulders and run out, others only
// open towards the hem. In the middle they are flat, so that the picture can be read.
float ridgeAt(float u, float at, float width) { float d=(u-at)/width; return exp(-d*d); }
float fold(float u, float v) {
    float time=TextureMat[3].w*0.30, sway=0.012*sin(v*3.4+time)+0.007*sin(v*7.3-time*1.7);
    float x=u+sway, open=smoothstep(0.05,0.95,v), top=1.-smoothstep(0.15,0.85,v);
    float f=0.95*ridgeAt(x,0.055+0.020*v,0.040+0.020*v)*(0.55+0.45*open);
    f+=0.80*ridgeAt(x,0.215-0.045*v,0.036+0.026*v)*(0.40+0.60*open);
    f+=0.50*ridgeAt(x,0.330-0.070*v,0.030)*top;
    f+=0.42*ridgeAt(x,0.395+0.015*v,0.034+0.030*v)*open*open;
    f+=0.34*ridgeAt(x,0.545+0.060*v,0.026+0.020*v)*top;
    f+=0.46*ridgeAt(x,0.640+0.030*v,0.036+0.030*v)*open;
    f+=0.88*ridgeAt(x,0.795+0.035*v,0.034+0.024*v)*(0.35+0.65*open);
    f+=0.60*ridgeAt(x,0.890-0.030*v,0.024)*top;
    f+=0.92*ridgeAt(x,0.950-0.010*v,0.036+0.018*v)*(0.60+0.40*open);
    return min(f,1.25);
}void cloth(float u, float v, out vec3 p, out vec3 n) {
    float gx=u*float(CX-1), gy=v*float(CY-1);
    int ix=min(int(gx),CX-2), iy=min(int(gy),CY-2);
    vec4 wx=curve(gx-float(ix)), wy=curve(gy-float(iy)), dx=slope(gx-float(ix)), dy=slope(gy-float(iy));
    vec3 pu=vec3(0.), pv=vec3(0.);
    p=vec3(0.);
    for (int j=0;j<4;j++) {
        vec3 along=vec3(0.), turn=vec3(0.);
        for (int i=0;i<4;i++) {
            vec3 at=point(ix+i-1,iy+j-1);
            along+=at*wx[i];
            turn+=at*dx[i];
        }
        p+=along*wy[j];
        pu+=turn*wy[j];
        pv+=along*dy[j];
    }
    // pu (+x right) x pv (-y down) points toward +z (away from back).
    n=cross(pv,pu);
    float l=length(n);
    n=l<1e-5?vec3(0.,0.,1.):n/l;
    ridge=fold(u,v);
    float size=ColorModulator.x, deep=size*(0.42+0.62*v);
    if (deep>0.) {
        // The derivatives above are per point of the net, these are per width and per length.
        float du=(fold(u+0.004,v)-fold(u-0.004,v))/0.008*deep/float(CX-1);
        float dv=((fold(u,v+0.004)-fold(u,v-0.004))/0.008*deep+size*0.62*ridge)/float(CY-1);
        p+=n*(ridge*deep);
        vec3 bent=cross(pv+n*dv,pu+n*du);
        l=length(bent);
        if (l>1e-5) n=bent/l;
    }
}
vec2 lightAt(float both) { return vec2(floor(both/4096.), mod(both,4096.))/16.; }

void main() {
    int i=gl_VertexIndex;
    float u, v, side=0., layer;
    if (i<SIDE*2) {
        int at=i%SIDE;
        u=float(at%NX)/float(NX-1);
        v=float(at/NX)/float(NY-1);
        layer=i<SIDE?1.:0.;
        side=i<SIDE?1.:-1.;
    } else {
        i-=SIDE*2;
        layer=float(i%2);
        i/=2;
        if (i<NY*2) {
            u=i<NY?0.:1.;
            v=float(i%NY)/float(NY-1);
        } else {
            i-=NY*2;
            u=float(i%NX)/float(NX-1);
            v=i<NX?0.:1.;
        }
    }

    vec3 p, n;
    cloth(u, v, p, n);
    // Offset inner surface toward player's back.
    if (layer<0.5) p-=n*THICK;

    vec4 mv=ModelViewMat*vec4(p,1.0);
    gl_Position=ProjMat*mv;
    seen=mv.xyz;
    capeUv=vec2(u, v);
    faceSide=side;
    normalView=normalize(mat3(ModelViewMat)*(side<0.0?-n:n));
    lamp=lightAt(TextureMat[3].z);
}
