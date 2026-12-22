#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 uv;
layout(location=1) in vec4 tint;
layout(location=2) flat in vec3 surface;
layout(location=3) flat in vec3 edgeColor;
layout(location=4) in float span;
layout(location=5) in vec3 localPos;
layout(location=0) out vec4 fragColor;
const float TAU=6.28318530718;
float stroke(float sd,float w) {
    float px=max(1.e-5,fwidth(sd));
    return clamp(.5+(w-abs(sd))/px,0.,1.)*min(1.,2.*w/px);
}
// A round glow that is really zero at the sides of its square.
float halo(float d2,float falloff) {
    float rest=exp2(-falloff);
    return max(0.,exp2(-falloff*d2)-rest)/(1.-rest);
}
vec4 hash4(vec4 p) {
    p=fract(p*.1031);
    p*=p+33.33;
    return fract(p*(p+p));
}
float noise3(vec3 p) {
    vec3 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    vec4 n=dot(i,vec3(1.,57.,113.))+vec4(0.,1.,57.,58.);
    vec4 h=mix(hash4(n),hash4(n+113.),f.z);
    vec2 pair=mix(h.xy,h.zw,f.y);
    return mix(pair.x,pair.y,f.x);
}
float eddy(vec2 p) {
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    vec4 n=hash4(dot(i,vec2(1.,57.))+vec4(0.,1.,57.,58.));
    vec2 pair=mix(n.xy,n.zw,f.y);
    return mix(pair.x,pair.y,f.x)-.5;
}
// Increasing temperature goes from saturated edges to bright hot cores,
// preserving the hue of both user-selected colors.
vec3 flameColor(float heat) {
    vec3 rim=edgeColor*edgeColor;
    vec3 amber=mix(rim,tint.rgb*tint.rgb,smoothstep(.04,.58,heat));
    vec3 hot=mix(amber,tint.rgb,smoothstep(.47,.73,heat));
    return mix(hot,vec3(1.,.985,.86),.91*smoothstep(.66,1.,heat));
}
bool flameVisible(float heat,float g,float limit) {
    return .39*smoothstep(.14,.41,heat)+.048*g*smoothstep(-.28,.2,heat)>limit;
}
void main() {
    float part=surface.x,g=surface.y,t=surface.z;
    vec3 col=tint.rgb;
    float a;
    if(part==0.) {
        float tail=1.-smoothstep(.0,.84,uv.x);
        float d=abs(uv.y);
        float core=stroke(uv.y,.033+.108*tail);
        float line=stroke(uv.y-.34,.028)*(.5+.5*sin(uv.x*31.));
        a=(.22+.78*tail)*(core+.72*line+.67*g*exp2(-d*d*8.))*(1.-smoothstep(.62,1.,abs(span)));
        col=mix(col,vec3(1.),.8*core*tail);
    } else if(part==1. || part==6.) {
        vec2 p=abs(uv);
        float d=length(p);
        float star=(p.x+p.y+14.*p.x*p.y-.72)/length(1.+14.*p);
        float core=part==6.?1.-smoothstep(.10,.32,d):1.-smoothstep(-.026,.038,star);
        a=core+.78*g*halo(d*d,6.);
        col=mix(col,vec3(1.),.82*core);
    } else if(part==2.) {
        float h=localPos.y,r=length(localPos.xz);
        if(h<0. || h>1.87 || r>1.08 || r<.19) discard;
        float density=smoothstep(.0,.085,h)*(1.-smoothstep(1.48,1.87,h))
                     *smoothstep(.19,.36,r)*(1.-smoothstep(.87,1.08,r));
        // Coverage below a third of an 8-bit step cannot change the image. The
        // bound uses the hottest possible noise, then refines it per octave.
        float limit=.0013/max(1.e-6,.6932*span*density*tint.a);
        float cool=.71*(1.-abs(r-.62+.09*h)*2.65)-.63*h-.775;
        if(limit>=.39+.048*g || !flameVisible(cool+1.55,g,limit)) discard;
        float angle=-t*.17+.24*h;
        vec2 axis=vec2(cos(angle),sin(angle));
        vec2 xz=mat2(axis,vec2(-axis.y,axis.x))*localPos.xz;
        vec3 p=vec3(xz*4.2,h*1.65-t*2.48);
        p.xy+=.39*sin(p.yx*1.31+p.z*2.2+t*.9);
        float f=.63*noise3(p);
        if(!flameVisible(cool+1.55*(f+.37),g,limit)) discard;
        f+=.26*noise3(p*2.09+vec3(.5,2.,t*.67));
        if(!flameVisible(cool+1.55*(f+.11),g,limit)) discard;
        f+=.11*noise3(p*4.16);
        float fuel=1.-abs(r-.62+.09*h)*2.65;
        float heat=.71*fuel+1.55*(f-.5)-.63*h;
        col=flameColor(heat+.22*(1.-h));
        a=1.-exp2(-span*density*(.39*smoothstep(.14,.41,heat)+.048*g*smoothstep(-.28,.2,heat)));
    } else if(part==12.) {
        float y=uv.y;
        float phase=localPos.x;
        float time=t*(1.82+.87*localPos.z);
        float drift=y*4.5-time;
        vec2 p=vec2(uv.x*1.65+localPos.y,drift);
        // Advect broad curls and fine filaments upwards at different speeds.
        float curl=eddy(p*.73)+.44*eddy(p*1.61+vec2(1.,-time*.29));
        float x=uv.x+(.16+.39*y)*sin(1.76*drift+phase)*y+.54*curl;
        p.x+=.86*curl;
        p.y+=.24*sin(3.*x+drift+phase);
        float detail=eddy(p*2.1)+.51*eddy(p*4.37+vec2(0.,time*.53))
                    +.23*eddy(p*9.04+vec2(phase,-time*.78));
        float fuel=.58-.72*y+.18*sin(2.6*drift+phase)+.26*detail;
        float field=fuel-abs(x+.21*detail);
        float heat=.12+.64*field+.52*(1.-y)+.29*detail+.13*curl;
        float mask=smoothstep(.0,.10,y)*(1.-smoothstep(.78,1.,y))
                   *(1.-smoothstep(.76,1.,abs(uv.x)));
        float front=smoothstep(-.083,.105,field);
        float wisp=exp2(-26.*abs(field))*(.48+.52*smoothstep(-.35,.2,detail));
        col=flameColor(heat+.17*wisp);
        a=mask*(front*(.84-.22*y)+.28*wisp+.22*g*exp2(-6.*abs(field)));
    } else if(part==13.) {
        vec2 p=vec2(uv.x,uv.y*.72);
        float d=length(p);
        float spark=1.-smoothstep(.055,.21,d);
        col=mix(col,vec3(1.,.97,.77),spark*.85);
        a=spark+.76*g*halo(dot(uv,uv),9.);
    } else if(part==3.) {
        float r=length(uv),theta=atan(uv.y,uv.x+.00001);
        if(r>1.34) discard;
        float ring=max(stroke(r-.9,.011),stroke(r-.705,.009));
        ring=max(ring,stroke(r-.944,.004));
        float tick=abs(sin(48.*theta));
        float marks=stroke(tick,.19)*smoothstep(.832,.85,r)*(1.-smoothstep(.88,.89,r));
        vec2 cell=vec2((fract(theta*18./TAU+.5)-.5)*.26,r-.773);
        float glyph=stroke(abs(cell.x)+abs(cell.y)-.046,.007);
        float tri=cos(mod(theta+t*.47,TAU/3.)-TAU/6.)*r;
        float other=cos(mod(theta+t*.47+TAU/6.,TAU/3.)-TAU/6.)*r;
        float star=max(stroke(tri-.34,.008),stroke(other-.34,.008));
        float ink=max(max(ring,marks),max(glyph,star));
        float glow=exp2(-abs(r-.90)*26.)+.8*exp2(-abs(r-.70)*27.);
        col=mix(col,edgeColor,.48+.44*cos(theta*3.-t*2.));
        col=mix(col,vec3(1.),.57*ink);
        a=ink+g*.5*glow+.08*(1.-smoothstep(.7,.9,r));
    } else if(part==4.) {
        a=g*.65*halo(dot(uv,uv),5.);
    } else if(part==7.) {
        float d=length(uv);
        col=flameColor(.48);
        a=.67*g*exp2(-9.*(d-.36)*(d-.36))*(1.+.08*cos(t*6.))*(1.-smoothstep(.73,1.,d));
    } else if(part==8.) {
        float d=length(vec2(uv.x-clamp(uv.x,0.,span),uv.y));
        float bolt=stroke(d,.105);
        col=mix(col,vec3(1.),.94*bolt);
        a=bolt+.62*g*halo(d*d,6.);
    } else if(part==9. || part==10.) {
        bool flower=part==9.;
        vec2 p=uv;
        float r=length(p);
        if(flower) {
            float sector=mod(atan(p.y,p.x+.00001)+TAU*.1,TAU*.2)-TAU*.1;
            p=vec2(sin(sector),cos(sector))*r;
            p.y=(p.y-.40)*1.23;
        }
        float d=length(vec2(p.x*(flower?1.97:1.58),p.y))-.66-.24*p.y+.15*exp2(-90.*p.x*p.x)*smoothstep(.27,.58,p.y);
        float petal=1.-smoothstep(-.02,.03,d);
        col=mix(edgeColor,col,smoothstep(-.46,.56,p.y));
        col=mix(col,vec3(1.),.44*exp2(-150.*p.x*p.x)+.33*smoothstep(-.09,0.,d));
        if(flower) {
            float stamen=1.-smoothstep(.095,.12,r);
            col=mix(col,vec3(1.,.86,.41),stamen);
        }
        a=.99*petal+.31*g*halo(r*r,4.);
    } else if(part==11.) {
        // Two interleaved lattices with a whole number of cells around the equator.
        vec2 stride=vec2(1.,1.732051);
        vec2 grid=(uv-.5)*vec2(22.,11.);
        vec2 d1=mod(grid+.5*stride,stride)-.5*stride,d2=mod(grid,stride)-.5*stride;
        vec2 cell=dot(d1,d1)<dot(d2,d2)?d1:d2;
        vec2 id=grid-cell;
        float dist=.5-max(abs(cell.x),dot(abs(cell),vec2(.5,.866025)));
        float edge=stroke(dist,.016);
        float rim=pow(1.-clamp(abs(span),0.,1.),3.);
        float wave=sin(3.8*localPos.y-2.3*t+.65*localPos.z);
        float scan=exp2(-14.*wave*wave);
        float pulse=pow(.5+.5*sin(dot(id,vec2(53.,17.))+t*2.),5.);
        float mask=1.-smoothstep(.78,.98,abs(localPos.y));
        col=mix(edgeColor,col,.36+.45*scan+.18*localPos.y);
        col=mix(col,vec3(1.),.56*edge*scan+.32*rim);
        a=(span<0.?.50:1.)*(.032+.48*rim+.10*scan+
          mask*(.19*pulse+edge*(.27+.61*scan+.22*pulse)+g*.23*exp2(-dist*15.)));
    } else {
        float edge=min(uv.x,min(uv.y,1.-uv.x-uv.y));
        col=mix(col,vec3(1.),.64*(1.-smoothstep(.012,.064,edge)));
        a=1.;
    }
    fragColor=vec4(col,tint.a*clamp(a,0.,1.));
}
