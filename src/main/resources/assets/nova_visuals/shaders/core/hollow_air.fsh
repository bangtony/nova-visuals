#version 330
#extension GL_ARB_separate_shader_objects : require
#include <nova_visuals:hollow.glsl>
layout(location=0) in vec2 uv;
layout(location=1) flat in vec4 look;
layout(location=2) in float along;
layout(location=3) flat in vec3 tint;
layout(location=0) out vec4 fragColor;
/** One ray of the star: a needle that gets thinner to its end. */
float needle(vec2 p,vec2 way,float len,float wide) {
    float l=dot(p,way),d=abs(dot(p,vec2(-way.y,way.x))),k=1.0-l/len;
    if (l<0.0 || k<=0.0) return 0.0;
    float w=wide*k+0.0012;
    return smoothstep(w+max(fwidth(d),0.0008),w*0.35,d)*min(k*2.5,1.0);
}
void main() {
    float kind=look.x,r=length(uv);
    vec4 result;
    if (kind<0.5) result=vec4(0.0,0.0,0.0,smoothstep(1.0,0.15,r));
    else if (kind<1.5) {
        // White with a hard edge, and violet light around it.
        float d=length(vec2(max(abs(uv.x)-along,0.0),uv.y));
        if (d>=1.0) discard;
        float soft=max(fwidth(d),0.02),core=1.0-smoothstep(0.24-soft,0.24+soft,d),g=(1.0-d)*(1.0-d);
        // Two pieces share the light around their joint.
        g*=abs(uv.x)>along?0.5:1.0;
        result=vec4(vec3(0.62,0.14,1.15)*g*0.95+vec3(1.10,0.96,1.15)*core,0.85*core+0.12*g);
    } else if (kind<2.5) {
        // The star of the film: a white heart with a crown of short spikes, eight long needles that turn red at their ends, and blue light around it.
        float s=look.y,R=0.078*s,out1=smoothstep(1.0,0.6,r),long1=min(0.12+0.44*s,1.0);
        float heart=smoothstep(R*1.15,R*0.45,r),rays=0.0;
        for (int i=0;i<8;i++) {
            float a=0.7854*float(i)+(i%2==1?0.10:0.0),len=long1*(i%2==0?(i%4==2?0.98:0.72):0.62+0.14*hash(float(i)+3.0));
            rays+=needle(uv,vec2(cos(a),sin(a)),len,(i%2==0?0.0072:0.0056)*(0.45+0.55*s*s+1.1*max(s-1.2,0.0)));
        }
        float a=(atan(uv.y,uv.x)/6.2831853+0.5)*30.0,h=hash(floor(a)+7.0),spike=R*(1.0+1.35*h*h);
        float crown=smoothstep(0.0,0.35,(1.0-r/spike)*0.9-abs(fract(a)-0.5)*2.0*smoothstep(R*0.4,spike,r))*step(r,spike);
        vec3 c=mix(vec3(1.35,0.34,0.62),vec3(1.5,1.35,1.55),smoothstep(0.55,0.10,r/long1))*min(rays,1.0);
        c+=vec3(1.7,1.65,1.75)*max(heart,crown);
        c+=vec3(0.16,0.52,1.25)*exp(-r/(R*1.5+0.008))*1.25*s+vec3(0.20,0.16,0.85)*exp(-r/(R*3.4+0.014))*0.55;
        result=vec4(c,0.85*max(heart,crown)+0.25*min(rays,1.0))*out1;
    } else if (kind<3.5) {
        float s=max(1.0-abs(uv.x),0.0),t=max(1.0-abs(uv.y),0.0);
        result=vec4(vec3(1.35,0.45,0.95)*s*t*t*0.7+vec3(1.3,1.25,1.4)*s*s*pow(t,1.6),0.30*s*s*t);
    } else if (kind<4.5) {
        float soft=max(fwidth(r)*1.4,0.006),ang=atan(uv.y,uv.x),line=smoothstep(soft*2.2,0.0,abs(r-0.94)),in1=smoothstep(0.52,0.94,r)*step(r,0.94);
        float bead=pow(noise(uv/max(r,1e-3)*5.0+look.y*3.0),5.0)*3.2;
        result=vec4(tint*(line*(0.55+bead)+in1*in1*0.10)+vec3(1.0)*line*bead*0.7,0.05*line);
    } else if (kind<5.5) {
        float t=1.0-abs(uv.x),s=smoothstep(-1.0,0.6,uv.y)*smoothstep(1.0,0.7,uv.y);
        result=vec4((tint+vec3(0.5)*t*t)*t*s,0.10*t*s);
    } else if (kind<6.5) {
        float s=max(1.0-r,0.0);
        result=vec4(tint*s*s+vec3(0.5,0.6,0.6)*pow(s,6.0),0.0);
    } else if (kind<7.5) result=vec4(tint,0.55);
    else if (kind<8.5) {
        // Thin upright rays that fade out above.
        float s=max(1.0-uv.x*uv.x,0.0),h=0.5+0.5*uv.y,fine=0.45+0.75*noise(vec2(uv.x*7.0+look.y,look.y+Right.w*1.7));
        float a=s*s*fine*pow(1.0-h,1.6)*smoothstep(0.0,0.03,h);
        result=vec4(mix(vec3(0.42,0.08,1.10),vec3(1.30,0.62,1.50),pow(1.0-h,3.0)*s)*a,0.10*a);
    } else if (kind>12.5) {
        // A ring that leaves the star: a thread of fine dust with glints on it.
        float turn=atan(uv.y,uv.x)/6.2831853+0.5,d=(r-0.94)*along,arc=6.2831853*0.94*along;
        if (r>=1.0) discard;
        float soft=max(fwidth(d),0.0012),wave=noise(vec2(turn*40.0,look.y))-0.5;
        d+=wave*0.005;
        float line=exp(-abs(d)/(0.0035+soft))*(0.35+0.65*noise(vec2(turn*17.0,look.y*3.1))),dust=step(0.90,hash(vec3(floor(uv*along*170.0),look.y+floor(Right.w*8.0))))*exp(-abs(d)/0.016);
        float cells=22.0,x=turn*cells,id=floor(x),h=hash(id*3.1+look.y*5.7),k=hash(id+look.y);
        vec2 e=vec2((fract(x)-0.3-0.4*k)*arc/cells,d);
        float g=0.0,big=0.004+0.034*(h-0.58)/0.42*(0.4+0.6*k);
        if (h>0.58) g=exp(-dot(e,e)/(big*big*0.30))*1.6+exp(-abs(e.x)/0.0016)*exp(-abs(e.y)/(big*1.7))+exp(-abs(e.y)/0.0016)*exp(-abs(e.x)/(big*1.7));
        g*=0.55+0.45*hash(vec3(id,look.y,floor(Right.w*15.0)));
        // The air behind it is a little lighter.
        float in1=smoothstep(0.60,0.94,r)*step(r,0.94);
        result=vec4(vec3(0.98,0.70,1.40)*(line+dust*0.8)+vec3(1.45,1.35,1.60)*g+vec3(0.40,0.20,0.85)*in1*in1*0.10,0.12*line+0.45*min(g,1.0));
    } else if (kind>9.5) {
        // Blood: a thread with a drop at its end, a pool in pixels of the ground, a plain pixel.
        if (kind<10.5) {
            float h=(0.5-0.5*uv.y)*along,wide=mix(0.45,1.0,smoothstep(along-3.2,along-1.2,h))*smoothstep(along,along-0.9,h);
            if (abs(uv.x)>wide) discard;
            result=vec4(tint*(1.0+1.1*step(abs(uv.x+0.30*wide),0.18*wide)),1.0);
        } else if (kind<11.5) {
            vec2 p=(floor(uv*look.z*16.0)+0.5)/16.0;
            float far=length(p)/look.z+0.55*(noise(p*4.0+look.y)-0.5)+0.12*(hash(vec3(p*16.0,look.y))-0.5);
            if (far>0.80) discard;
            result=vec4(tint*(far>0.68?0.75:1.0+0.9*step(0.72,noise(p*5.0+look.y+9.0))),1.0)*0.94;
        } else result=vec4(tint,1.0);
    } else {
        // A wave over the ground, torn in its front.
        float n=noise(uv/max(r,1e-3)*7.0+look.y*5.0),front=0.90+0.08*n,x=(front-r)/(0.10+0.30*look.z);
        if (r>=1.0 || x<0.0) discard;
        float a=exp(-x*x*2.2)*(1.0-look.z)*(0.55+0.6*n);
        result=vec4(mix(vec3(0.45,0.08,1.15),vec3(1.35,0.80,1.50),exp(-x*7.0))*a,0.22*a);
    }
    result*=look.w*Shown.w;
    if (result.a+result.b+result.r<0.004) discard;
    fragColor=result;
}
