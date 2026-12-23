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
layout(location=1) out vec3 rest;
layout(location=2) out vec3 seen;
// One pixel of the texture to the right and one up: in the view, and in the pose of rest.
layout(location=3) flat out vec3 across;
layout(location=4) flat out vec3 upward;
layout(location=5) flat out vec3 restAcross;
layout(location=6) flat out vec3 restUpward;
layout(location=8) out vec2 lamp;
layout(location=7) flat out vec4 crease; // where this sheet hangs on the wing, and how far it is folded there

// Units are the pixels of a skin: x to the right and z backwards for somebody behind the player, the feet at y=0.
// Six flat sheets per side in the pose of rest: arm, coverts, inner fan, lower wing, secondaries, outer hand.
const vec3 CORNER[6]=vec3[](vec3(.323,16.027,2.731),vec3(-.962,13.838,1.507),vec3(4.158,18.561,3.317),
                            vec3(-2.001,5.895,5.996),vec3(4.794,13.803,.653),vec3(4.375,15.356,-.267));
const vec3 RIGHT[6]=vec3[](vec3(11.555,1.652,2.784),vec3(7.645,-3.796,9.672),vec3(12.478,-1.126,4.155),
                           vec3(11.894,-1.112,5.615),vec3(5.316,-5.141,10.934),vec3(9.213,-4.136,16.329));
const vec3 UP[6]=vec3[](vec3(-1.167,11.752,-2.129),vec3(6.636,11.024,-.919),vec3(2.338,15.795,-2.74),
                        vec3(2.744,14.449,-2.95),vec3(5.848,11.548,2.587),vec3(7.519,19.595,.721));
// The place of the sheet in the texture, in pixels.
const vec4 RECT[6]=vec4[](vec4(0,72,40,40),vec4(43,72,43,43),vec4(72,0,44,54),
                          vec4(88,72,44,50),vec4(131,0,44,44),vec4(0,0,64,70));
const vec2 ATLAS=vec2(192.,128.);

const vec3 ARM=vec3(1.86,20.22,2.28),FAN=vec3(7.6,22.4,3.75),LOWER=vec3(.56,19.38,2.5),HAND=vec3(10.24,20.38,6.49);
const vec3 COVERTS=vec3(4.846,20.03,3.485),WRIST=vec3(7.108,19.686,7.209);
const vec3 SHOULDER=vec3(1.,20.,2.2);
// Feathers lie on each other like tiles. In depth only, these sheets count as nearer to the back than they are.
const float UNDER[6]=float[](0.,1.5,0.,0.,3.,0.);

mat3 turnX(float a) { float c=cos(a),s=sin(a); return mat3(1,0,0, 0,c,s, 0,-s,c); }
mat3 turnY(float a) { float c=cos(a),s=sin(a); return mat3(c,0,-s, 0,1,0, s,0,c); }
mat3 turnZ(float a) { float c=cos(a),s=sin(a); return mat3(c,s,0, -s,c,0, 0,0,1); }

// One beat is two waves over a middle position. Every hinge has its own delay, that is what makes the wing soft.
mat3 beat(vec3 middle,vec3 a,vec3 late,vec3 b,vec3 later) {
    float t=ColorModulator.x*6.2831853;
    vec3 r=radians(middle+ColorModulator.y*(a*cos(t-radians(late))+b*cos(2.*t-radians(later))));
    return turnX(r.x)*turnY(r.y)*turnZ(r.z);
}
// A turn about any axis, its length is the angle.
mat3 turn(vec3 w) {
    float a=length(w);
    if(a<1e-5) return mat3(1.);
    vec3 n=w/a;
    float c=cos(a),s=sin(a);
    return mat3(c)+(1.-c)*outerProduct(n,n)+s*mat3(0.,n.z,-n.y, -n.z,0.,n.x, n.y,-n.x,0.);
}
// One slow wave: the feathers that follow the arm and the hand a little behind them.
mat3 follow(vec3 middle,vec3 a,vec3 b) {
    float t=ColorModulator.x*6.2831853;
    return turn(middle+ColorModulator.y*(a*cos(t)+b*sin(t)));
}
vec3 about(vec3 p,vec3 hinge,mat3 by) { return by*(p-hinge)+hinge; }

// From the pose of rest to this moment of the beat.
vec3 pose(vec3 p,int part) {
    if(part<3) {
        if(part==2) p=about(p,FAN,beat(vec3(-5.03,5.10,3.98),vec3(5.36,5.78,6.46),vec3(-3.9,140.1,-128.7),
                                       vec3(.30,.44,.20),vec3(174.,-172.5,-69.4)));
        if(part==1) p=about(p,COVERTS,follow(vec3(.1134,.1218,.0291),vec3(-.1134,-.1218,-.0291),vec3(.0337,-.0832,.0089)));
        p=about(p,ARM,beat(vec3(.82,-14.89,4.28),vec3(7.25,18.46,4.73),vec3(98.4,39.1,174.4),
                           vec3(.55,.33,.73),vec3(18.1,24.,30.3)));
    } else {
        if(part>3) {
            if(part==4) p=about(p,WRIST,follow(vec3(-.1317,-.1382,-.2390),vec3(-.1409,-.0029,-.0191),vec3(-.1252,-.0589,.0258)));
            p=about(p,HAND,beat(vec3(2.10,24.65,-8.49),vec3(3.07,26.15,10.51),vec3(168.9,159.,-25.2),
                                vec3(1.35,.30,1.20),vec3(-43.,178.7,141.7)));
        }
        p=about(p,LOWER,beat(vec3(11.51,-8.61,10.52),vec3(17.98,12.05,12.61),vec3(130.8,51.3,166.4),
                             vec3(.31,1.16,1.92),vec3(37.4,-30.5,17.3)));
    }
    return p;
}
// Light of the world, eased on the processor: block and sky in one number.
vec2 lightAt(float both) { return vec2(floor(both/4096.),mod(both,4096.))/16.; }
/** From the light at the body to the light next to the tip of this wing. */
vec2 lampFor(vec3 p) {
    return mix(lightAt(TextureMat[3].x),lightAt(p.x>0.?TextureMat[3].y:TextureMat[3].w),clamp((abs(p.x)-2.)/(17.*ColorModulator.z),0.,1.));
}
void main() {
    int q=gl_VertexIndex/4,c=gl_VertexIndex%4,part=q%6;
    vec2 st=vec2(c==1||c==2?1.:0.,c>=2?1.:0.);
    uv=(RECT[part].xy+vec2(st.x,1.-st.y)*RECT[part].zw)/ATLAS;
    rest=CORNER[part]+RIGHT[part]*st.x+UP[part]*st.y;
    vec3 p=pose(rest,part);
    vec3 right=pose(rest+RIGHT[part],part)-p,up=pose(rest+UP[part],part)-p;
    vec3 arm=pose(CORNER[0],0);
    arm=normalize(cross(pose(CORNER[0]+RIGHT[0],0)-arm,pose(CORNER[0]+UP[0],0)-arm));
    crease=vec4(part==1?COVERTS:part==2?FAN:part==3?LOWER:part==4?WRIST:part==5?HAND:ARM,1.-abs(dot(arm,normalize(cross(right,up)))));
    p=(p-SHOULDER)*ColorModulator.z+SHOULDER;
    p.z+=ColorModulator.w;
    if(q>=6) {
        p.x=-p.x;
        right.x=-right.x;
        up.x=-up.x;
    }
    lamp=lampFor(p);
    across=mat3(ModelViewMat)*right*ColorModulator.z/RECT[part].z;
    upward=mat3(ModelViewMat)*up*ColorModulator.z/RECT[part].w;
    restAcross=RIGHT[part]/RECT[part].z;
    restUpward=UP[part]/RECT[part].w;
    vec4 view=ModelViewMat*vec4(p,1.);
    seen=view.xyz;
    gl_Position=ProjMat*view;
    if(UNDER[part]>0.) {
        vec4 lower=ProjMat*(ModelViewMat*vec4(p.xy,p.z-UNDER[part]*ColorModulator.z,1.));
        if(lower.w>.05 && gl_Position.w>.05) gl_Position.z=lower.z/lower.w*gl_Position.w;
    }
}
