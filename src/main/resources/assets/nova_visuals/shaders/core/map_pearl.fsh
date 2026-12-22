#version 330
#extension GL_ARB_separate_shader_objects : require
layout(std140) uniform MapView { mat4 View; };
layout(location=0) in vec2 uv;
layout(location=1) in vec2 along;
layout(location=2) flat in int kind;
layout(location=0) out vec4 fragColor;

float hair(float d,float w) { return exp(-d*d/(w*w)); }
void emit(vec3 light,float cover) {
    light*=View[0].w;
    if(max(max(light.r,light.g),light.b)<.003) discard;
    fragColor=vec4(light,clamp(cover*View[0].w,0.,1.));
}
// RGB is light split by a prism: a red, a green and a blue ray, which are white where they meet.
const mat3 PRISM=mat3(1.,.07,.26, .06,1.,.40, .24,.26,1.);
const vec3 THIRDS=vec3(0.,2.0943951,4.1887902);
vec3 rainbow(float hue) {
    vec3 w=max(.5+.5*cos(6.2831853*hue-THIRDS),0.),c=PRISM*(w*sqrt(w));
    return c/max(max(c.r,c.g),c.b);
}
// How strong each ray is at x. They wind around each other, and one after another takes the lead.
vec3 braid(float x,float turn,float lead,float swing,float width,float px) {
    vec3 a=turn+THIRDS,d=x-swing*sin(a);
    float w=max(width,px*.8);
    return exp(-d*d/(w*w))*min(1.,.35+width/w)*(.8+.2*cos(a))*(.38+.62*(.5+.5*cos(lead-THIRDS)));
}
void main() {
    vec3 tint=View[0].r>=0.?View[0].rgb:rainbow((kind==0?along.y*.8:kind==1?atan(uv.y,uv.x)/6.28318530718:0.)-View[2].y*.25);
    vec3 hot=mix(tint,vec3(1.),.6);
    float clock=View[2].y,age=View[2].z;
    bool prism=View[0].r<0.;
    if(kind==0) {
        // Bright behind the pearl, a row of dashes ahead of it.
        float behind=smoothstep(.012,-.012,along.x-View[2].x);
        float q=abs(fract(along.y*11.-clock*1.1)-.5),dash=1.-smoothstep(.22,.30,q);
        float run=fract(along.y*1.6-clock*.9);
        run=run*run*run*run*smoothstep(1.,.92,run);
        float body=max(behind,dash*.75*(1.-View[3].z)),core=hair(uv.y,1.)*body;
        // The line grows out of its first point instead of being cut there.
        body*=smoothstep(0.,.1,along.x);
        // A dark edge keeps the line readable over snow and sand.
        float shade=hair(uv.y,1.9)*body*.55;
        if(prism) {
            float open=smoothstep(0.,.2,along.x)*smoothstep(1.,.8,along.x);
            vec3 rays=braid(uv.y,along.y*24.-clock*3.2,along.y*5.-clock*1.6,1.5*open,.72,fwidth(uv.y))*body;
            emit(PRISM*rays*1.25+hair(uv.y,.8)*run*body+tint*hair(uv.y,2.4)*.3*behind,max(max(max(rays.r,rays.g),rays.b),hair(uv.y,2.4)*body*.6));
            return;
        }
        emit(tint*core+hot*hair(uv.y,.55)*body*(.35+.65*run)+tint*hair(uv.y,2.2)*.25*behind*smoothstep(0.,.1,along.x),max(core,shade));
    } else if(kind==1) {
        float r=length(uv);
        if(r>1.) discard;
        float px=fwidth(r),ring=hair(r-.42,max(.065,px)),beat=fract(clock*.8);
        float pulse=hair(r-.42-beat*.5,.07)*(1.-beat)*(1.-beat)*(1.-View[3].z);
        float middle=1.-smoothstep(.15,.15+2.*px,r);
        float flash=age<0.?0.:exp(-age*5.)*(1.-r);
        float solid=max(ring,middle);
        if(prism) {
            // Three rings drift apart and come together.
            vec3 d=r-.42-.05*sin(clock*2.2+THIRDS),w=vec3(max(.05,px)),rings=exp(-d*d/(w*w));
            emit((PRISM*rings+tint*pulse*.9+middle+flash)*along.x,max(max(max(rings.r,rings.g),rings.b),max(middle,hair(r-.42,.13)*.5))*along.x);
            return;
        }
        emit((tint*(ring+pulse*.9)+hot*(middle+ring*.3+flash))*along.x,max(solid,hair(r-.42,.13)*.5)*along.x);
    } else {
        float r=length(uv);
        if(r>1.) discard;
        float px=fwidth(r),ball=1.-smoothstep(.34-px,.34+px,r);
        emit(hot*ball+tint*(1.-r)*(1.-r)*.9,max(ball,(1.-r)*.35));
    }
}
