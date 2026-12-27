// What burns, smokes and shines in both views of the cigar. Fragment shaders only.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator; // x: seconds since the start
    vec3 ModelOffset;
};
float grain(vec2 p) {
    vec3 q=fract(p.xyx*.1031);
    q+=dot(q,q.yzx+33.33);
    return fract((q.x+q.y)*q.z);
}
float soft(vec2 p) {
    vec2 i=floor(p),f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(grain(i),grain(i+vec2(1.,0.)),f.x),mix(grain(i+vec2(0.,1.)),grain(i+1.),f.x),f.y);
}
/** A tongue of fire that stands on the lower edge of its quad. */
vec4 flame(vec2 uv) {
    float t=ColorModulator.x,h=clamp(uv.y*.5+.5,0.,1.);
    float lick=soft(vec2(uv.x*1.3+4.,h*2.4-t*6.5))-.5;
    float x=uv.x+(lick*.62+.12*sin(t*11.+h*5.))*h*h;
    float wide=1.30*sqrt(h)*pow(1.-h,.88)*(1.+.18*lick),d=abs(x)/max(wide,.001);
    float body=1.-smoothstep(.62,1.,d);
    float hot=1.-smoothstep(.10,.92,length(vec2(x/max(wide,.05),(h-.36)*1.75)));
    vec3 color=mix(vec3(1.,.30,.03),vec3(1.,.74,.22),smoothstep(0.,.45,hot));
    color=mix(color,vec3(1.,.97,.80),smoothstep(.40,.95,hot));
    // Blue where the gas comes out, and almost nothing right at the wick.
    float low=1.-smoothstep(.05,.27,h);
    color=mix(color,vec3(.16,.40,1.),low*.85);
    float alpha=body*mix(.94,.55,low)*smoothstep(1.,.80,h);
    alpha+=.22*exp(-max(d-1.,0.)*3.)*(1.-body)*(1.-h)*smoothstep(0.,.2,h)*(1.-smoothstep(.7,1.,abs(uv.x)));
    return vec4(color,alpha);
}
/** The burning end, seen from the front: grey ash with live cracks. Not lit it is a rolled leaf. */
vec3 ember(vec2 p,vec3 lit,float heat) {
    float t=ColorModulator.x,r=length(p),a=atan(p.y,p.x+.00001);
    float roll=abs(fract(r*2.6-a/6.2831853)-.5);
    vec3 leaf=lit*(.62+.70*smoothstep(.03,.16,roll));
    float burn=clamp(heat,0.,1.35);
    float crack=soft(p*3.1+vec2(t*.45,3.))*.62+soft(p*7.3-vec2(3.,t*.6))*.38;
    float live=smoothstep(.36,.68,crack+.20*smoothstep(.45,.95,r)+.22*(burn-.7));
    vec3 ash=vec3(.40,.35,.32)*(.55+.75*soft(p*10.));
    vec3 fire=mix(vec3(.62,.05,.0),vec3(1.,.34,.04),smoothstep(0.,.55,live));
    fire=mix(fire,vec3(1.,.80,.36),smoothstep(.55,1.,live)*min(1.,burn));
    return mix(leaf,mix(ash*(.35+.4*burn),fire,.18+.82*live),smoothstep(.05,.45,burn));
}
/** One puff of smoke with torn edges. */
vec4 smoke(vec2 uv,vec4 color,float seed) {
    float t=ColorModulator.x,r=length(uv);
    vec2 q=uv*1.6+vec2(seed*7.31,seed*3.17-t*.35);
    float n=soft(q)*.6+soft(q*2.3+5.)*.4;
    float body=1.-smoothstep(.10,.92,r+(n-.5)*.75);
    return vec4(color.rgb*(.80+.28*n),color.a*body*(.35+1.05*n)*(1.-smoothstep(.86,1.,r)));
}
/** Brushed steel, with the star of Nova engraved on the front. */
vec3 steel(vec3 color,vec2 uv,vec2 size,bool front) {
    float t=ColorModulator.x;
    vec2 near=min(uv,1.-uv)*size;
    float edge=min(near.x,near.y);
    float shine=.66+.52*exp(-pow((uv.x-.27-.03*sin(t*1.3))*6.5,2.))+.24*exp(-pow((uv.x-.80)*10.,2.));
    shine+=(soft(vec2(uv.x*70.,uv.y*2.5))-.5)*.10;
    shine*=mix(1.22,1.,smoothstep(.03,.07,edge));
    if(front) {
        vec2 p=(uv-.5)*size;
        float d=pow(sqrt(abs(p.x)+.0001)+sqrt(abs(p.y)+.0001),2.)-.42,aa=max(fwidth(d),.004);
        float cut=clamp(.5-d/aa,0.,1.);
        shine*=1.-.52*cut;
        shine+=.50*(1.-smoothstep(0.,.07+aa,abs(d)))*(.5+.5*sign(p.y));
        color=mix(color,color*vec3(1.05,.86,.62),cut*.8);
    }
    return color*shine;
}
vec4 cigar(int kind,vec4 color,vec2 uv,float heat) {
    const vec3 WARM=vec3(1.,.366,.05);
    if(kind==2) {
        // Round holes with a lit lower edge.
        vec2 hole=fract(uv*vec2(4.,3.))-.5;
        float d=length(hole),aa=max(fwidth(d),.01);
        color.rgb*=1.-.88*clamp((.26-d)/aa+.5,0.,1.);
        color.rgb*=1.+.35*(1.-smoothstep(.0,.07,abs(d-.31)))*step(0.,hole.y);
    } else if(kind==3) return flame(uv);
    else if(kind==4) {
        float r=max(0.,1.-length(uv));
        return vec4(color.rgb,color.a*r*r);
    } else if(kind==5) return smoke(uv,color,heat);
    else if(kind==6) return vec4(ember(uv,color.rgb,heat),1.);
    else if(kind==7 || kind==8) color.rgb=steel(color.rgb,uv,vec2(1.8,2.36),kind==8);
    else if(kind==9) {
        float d=length(uv);
        return vec4(mix(vec3(1.,.42,.06),vec3(1.,.95,.72),exp(-d*d*7.)),color.a*exp(-d*d*4.)*(1.-smoothstep(.8,1.,d)));
    }
    return vec4(color.rgb+heat*WARM,color.a);
}
