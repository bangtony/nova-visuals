#version 330
#extension GL_ARB_separate_shader_objects : require
#ifndef SHOWCASE
#include <minecraft:fog.glsl>
uniform sampler2D WorldLight;
#endif
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
uniform sampler2D Logo;
layout(location=0) in vec2 capeUv;
layout(location=1) in vec3 seen;
layout(location=2) in vec3 normalView;
layout(location=3) flat in float faceSide;
layout(location=4) in vec2 lamp;
layout(location=5) in float ridge;
layout(location=0) out vec4 fragColor;

// TextureMat[0] = (base.rgb, style)
// TextureMat[1] = (primary.rgb, glow)
// TextureMat[2] = (highlight.rgb, hue_or_neg1)
// TextureMat[3] = (shine, hurt, light_packed, time)

vec3 spectrum(float hue) {
    return mix(vec3(1.), clamp(abs(fract(hue+vec3(0.,2./3.,1./3.))*6.-3.)-1.,0.,1.), 0.80);
}
float hash21(vec2 p) {
    p=fract(p*vec2(123.34,456.21));
    p+=dot(p,p+45.32);
    return fract(p.x*p.y);
}
float noise(vec2 p) {
    vec2 i=floor(p), f=fract(p);
    f=f*f*(3.-2.*f);
    return mix(mix(hash21(i),hash21(i+vec2(1.,0.)),f.x),
               mix(hash21(i+vec2(0.,1.)),hash21(i+vec2(1.,1.)),f.x),f.y);
}
float fbm(vec2 p) {
    float v=0., a=0.5;
    for (int i=0;i<4;i++) { v+=a*noise(p); p*=2.05; a*=0.5; }
    return v;
}
vec2 hash22(vec2 p) { return vec2(hash21(p),hash21(p+19.19)); }
// How fbm falls to both sides over a step of 0.09. One look instead of three: every octave knows its own slope.
vec2 falls(vec2 p) {
    vec2 sum=vec2(0.);
    float a=0.5;
    for (int i=0;i<4;i++) {
        vec2 c=floor(p), f=p-c, u=f*f*(3.-2.*f), du=6.*f*(1.-f);
        float h0=hash21(c),h1=hash21(c+vec2(1.,0.)),h2=hash21(c+vec2(0.,1.)),h3=hash21(c+vec2(1.,1.));
        // The step is long for the finest creases, so they are flatter.
        float step_=0.09*exp2(float(i)*1.0356);
        sum-=a*step_*(1.-0.75*step_*step_)*du*(vec2(h1-h0,h2-h0)+(h0-h1-h2+h3)*u.yx);
        p*=2.05;
        a*=0.5;
    }
    return sum;
}

// Full inside of an edge, soft over one pixel.
float inside(float d) { return clamp(0.5-d/max(fwidth(d),1e-4),0.,1.); }
// Round stars, at most one in a cell. Some of them twinkle.
float stars(vec2 p, float cells, float share, float size, float time) {
    vec2 at=p*cells, cell=floor(at);
    float h=hash21(cell+cells);
    if (h>share) return 0.;
    vec2 off=fract(at)-0.5-(hash22(cell)-0.5)*0.6;
    return exp(-dot(off,off)/(size*size))*(0.55+0.45*sin(time*(1.2+2.*fract(h*91.))+h*340.));
}
// A feather from the root to its tip. Returns how far outside a point is, and in y how far along it stands.
vec2 feather(vec2 p, vec2 root, float angle, float size, float width) {
    vec2 way=vec2(cos(angle),sin(angle)), q=p-root;
    float along=dot(q,way)/size, side=dot(q,vec2(-way.y,way.x));
    // It hangs a little, and the tip is rounder than the root.
    side-=0.55*size*along*along*(0.5-0.5*angle);
    float halfWidth=width*sqrt(clamp(along*1.6+0.06,0.,1.))*sqrt(clamp(1.-pow(clamp(along,0.,1.),5.),0.,1.));
    return vec2(max(abs(side)-halfWidth,max(-along,along-1.)*size), along);
}

// The threads of a twill: every one goes over two others and then under two, one step further in every row, so that fine diagonal ribs
// appear. Returns the slope of the surface to both sides, how deep a gap between threads is, and how light this thread is.
vec4 twill(vec2 at) {
    vec2 cell=floor(at), f=fract(at)-0.5;
    float turn=mod(cell.x+cell.y,4.);
    bool warp=turn<2.;
    vec2 s=warp?f:f.yx;
    // Along the thread it comes up and goes down again.
    float along=(turn-(warp?0.:2.)+(warp?f.y:f.x)+0.5)*0.5-0.5;
    vec2 tilt=vec2(s.x*1.5, along*0.9);
    float gap=smoothstep(0.26,0.50,abs(s.x))*0.75+smoothstep(0.34,0.52,abs(along))*0.45;
    float own=hash21(vec2(warp?cell.x:cell.y,warp?3.:7.));
    return vec4(warp?tilt:tilt.yx, min(gap,1.), own);
}

// Fine scratches of a cape that has been worn: at most one short bent line in a cell. Returns how pale it is, and below it a thin shade.
vec2 scratches(vec2 p, float cells, float share, float px) {
    vec2 at=p*cells, cell=floor(at);
    float h=hash21(cell+cells*1.7);
    if (h>share) return vec2(0.);
    vec2 k=hash22(cell+5.3), f=fract(at)-0.5-(k-0.5)*0.35;
    float angle=0.35+2.4*fract(h*57.3), size=0.16+0.18*k.y;
    vec2 way=vec2(cos(angle),sin(angle));
    float along=dot(f,way)/size, side=dot(f,vec2(-way.y,way.x))+0.05*along*along*(k.x-0.5);
    // Never thinner than a pixel, but then paler, so that nothing flickers from further away.
    float thin=0.021, wide=max(thin,px*cells*0.7);
    float ends=smoothstep(1.,0.35,abs(along))*(0.55+0.45*fract(h*913.7))*thin/wide;
    return vec2(exp(-side*side/(wide*wide)), exp(-pow(side+wide*1.7,2.)/(wide*wide)))*ends;
}

void main() {
    // Of the two sides only the one that looks at us.
    vec3 n=normalize(normalView);
    vec3 eye=-normalize(seen);
    // Where it is seen from its very edge both may stay, so that no pixel is left out between them.
    if (faceSide!=0. && dot(n,eye)<-0.07) discard;
    float style=TextureMat[0].w;
    float glowAmt=TextureMat[1].w;
    float hue=TextureMat[2].w;
    float shineAmt=TextureMat[3].x;
    float hurt=TextureMat[3].y;
    float time=TextureMat[3].w;

    vec2 uv=capeUv;
    // One is the width of the cloth, y goes down from the shoulders to 1.6.
    vec2 q=vec2(uv.x-0.5, uv.y*1.6);

    vec3 baseCol=TextureMat[0].rgb;
    vec3 primCol=hue<0. ? TextureMat[1].rgb : spectrum(hue-0.25*uv.y)*0.92;
    vec3 highCol=hue<0. ? TextureMat[2].rgb : spectrum(hue+0.12-0.38*uv.y);

    // The cloth: darker at the shoulders, with a little of the main color at the hem.
    vec3 color=mix(baseCol*0.82, mix(baseCol,primCol,0.30), smoothstep(0.1,1.0,uv.y));
    float emissive=0.;

    if (style<0.5) {
        // Silk: broad folds that flow into each other, with light on their backs.
        vec2 w=q*vec2(1.5,0.85)+vec2(0.,-time*0.05);
        float bend=noise(w*1.7+vec2(time*0.07,2.7))*0.75+noise(w*3.1-vec2(time*0.05,8.1))*0.20;
        float wave=0.5+0.5*sin((q.x*1.25+q.y*0.62+bend*0.95)*8.4-time*0.55);
        float fine=0.5+0.5*sin((q.x*1.6+q.y*0.40+bend*1.25)*17.+time*0.30);
        float body=wave*0.84+fine*0.16;
        color=mix(mix(baseCol,primCol,0.20), primCol, smoothstep(0.02,0.80,body));
        float back=pow(smoothstep(0.35,1.0,body),2.6);
        color=mix(color, highCol, back*0.62);
        color*=mix(0.70,1.0,uv.y);
        emissive=back*0.26;
    } else if (style<1.5) {
        // Nova: the sign of the mod over a fine dust of stars, with three chevrons at the hem.
        float mist=fbm(q*vec2(2.6,2.2)+vec2(time*0.03,-time*0.05));
        vec2 luv=vec2(q.x/0.88+0.5,(q.y-0.66)/0.88+0.5);
        float box=step(0.,luv.x)*step(luv.x,1.)*step(0.,luv.y)*step(luv.y,1.);
        vec2 mark=texture(Logo,clamp(luv,0.,1.)).rg*box;
        float far=length(q-vec2(0.,0.66));
        color=mix(color, primCol, (0.34*exp(-far*far*7.)+0.16*smoothstep(0.42,0.75,mist))*(0.92+0.08*sin(time*1.1)));
        float dust=stars(q,11.,0.42,0.075,time)+0.7*stars(q+3.1,19.,0.35,0.10,time*0.8);
        dust*=1.-mark.r;
        color=mix(color, highCol, clamp(dust,0.,1.)*0.85);
        float down=q.y+abs(q.x)*0.55, signs=0.;
        for (int i=0;i<3;i++) {
            float beat=0.55+0.45*sin(time*1.6-float(i)*0.9);
            signs+=inside(abs(down-1.46+0.085*float(i))-0.012)*(0.85-0.25*float(i))*beat;
        }
        color=mix(color, mix(primCol,highCol,0.45), clamp(signs,0.,1.)*0.85);
        // A light goes over the sign now and then.
        float when=fract(time*0.16)*3.2-0.8, sweep=exp(-pow((q.x+q.y*0.6-when)*7.,2.));
        vec3 metal=mix(primCol, highCol, clamp(1.15-luv.y+0.25*sweep,0.,1.));
        color=mix(color, mix(metal,vec3(1.),0.55*sweep), mark.r);
        emissive=clamp(mark.r*0.9+dust*0.6+signs*0.4+mark.g*0.16, 0., 1.);
    } else if (style<2.5) {
        // Angel: two raised wings of real feathers under a halo.
        vec2 w=vec2(abs(q.x), q.y);
        float ray=exp(-pow(q.x*3.1/(0.35+q.y*0.55),2.))*smoothstep(1.55,0.25,q.y);
        color=mix(color, primCol, ray*0.34);
        color=mix(color, highCol, clamp(stars(q,13.,0.20,0.075,time),0.,1.)*0.55);
        float cover=0.;
        vec3 plume=vec3(0.);
        for (int row=0;row<2;row++) for (int i=0;i<7;i++) {
            float k=float(i)/6.;
            // From the longest feather at the bottom up to the shoulder, each one over the last.
            float angle=mix(1.18,-1.02,k)+0.04*sin(time*1.1+k*2.)+float(row)*0.06;
            float size=(0.23+0.15*k+0.04*sin(k*3.14))*(row==0?1.:0.56);
            vec2 f=feather(w, vec2(0.040+0.055*k,1.00-0.20*k), angle, size, row==0?0.037:0.033);
            float shape=inside(f.x);
            float shadow=clamp(1.-f.x*26.,0.,1.);
            plume*=1.-0.55*shadow*(1.-shape);
            vec3 tone=mix(primCol, highCol, clamp((row==0?0.25:0.62)+0.60*f.y,0.,1.));
            tone*=0.80+0.20*smoothstep(-0.034,-0.004,f.x);
            plume=mix(plume, tone, shape);
            cover=max(cover, shape);
        }
        float soft=exp(-length((w-vec2(0.17,0.86))*vec2(1.,0.8))*5.);
        color=mix(color, primCol, soft*0.38);
        color=mix(color, plume, cover);
        float ring=abs(length(vec2(q.x,(q.y-0.50-0.010*sin(time*1.4))*2.7))-0.125);
        float halo=inside(ring-0.018), shine=exp(-ring*22.);
        color=mix(color, highCol, clamp(halo+shine*0.40,0.,1.));
        emissive=clamp(cover*0.55+halo*0.95+shine*0.35+soft*0.18, 0., 1.);
    } else if (style<3.5) {
        // Flame: three curtains of fire from the hem, each with its own tongues.
        float high=1.6-q.y, heat=0.;
        color=mix(color, primCol, 0.30*smoothstep(1.35,0.1,high));
        for (int i=0;i<3;i++) {
            float k=float(i), many=2.6+0.9*k, edge=9.;
            for (int j=0;j<2;j++) {
                // A tongue is wide at the hem and bends more and more towards its tip.
                float s=float(j)*0.5+k*0.31;
                float at=q.x*many+s+(0.34*sin(high*5.2-time*2.3+k*2.1+float(j)*2.6)+0.12*sin(high*11.-time*3.7+k))*smoothstep(0.05,0.8,high);
                float cell=floor(at), tall=(1.06-0.33*k)*(0.42+0.58*noise(vec2(cell*3.7+float(j)*9.+k*17.,time*0.75)));
                float room=pow(clamp(1.-high/tall,0.,1.),0.85)*1.22-0.13;
                edge=min(edge,(abs(fract(at)-0.5)*2.-room)*0.5/many);
            }
            float shape=smoothstep(0.012,-0.012,edge);
            vec3 tone=i==0?mix(baseCol,primCol,0.72):i==1?primCol*1.06:mix(primCol,highCol,0.92);
            // Every tongue is brightest at its own outline.
            tone=mix(tone, highCol, 0.38*exp(-max(-edge,0.)*34.));
            color=mix(color, tone, shape*(i==0?0.80:0.94));
            heat=max(heat, shape*(0.42+0.25*k));
        }
        vec2 rise=vec2(q.x+0.05*sin(high*7.+time*1.3), high-time*0.22);
        float sparks=(stars(rise,8.,0.34,0.075,time*2.)+0.7*stars(rise+4.7,13.,0.24,0.09,time*2.4))*smoothstep(0.15,0.7,high)*smoothstep(1.6,0.9,high);
        color=mix(color, highCol, clamp(sparks,0.,1.));
        emissive=clamp(heat+sparks*0.9, 0., 1.);
    } else if (style<4.5) {
        // Aurora: curtains of light in the night above dark mountains.
        color=mix(baseCol*0.62, mix(baseCol,primCol,0.22), smoothstep(0.1,1.25,q.y));
        color=mix(color, highCol, clamp(stars(q,12.,0.34,0.07,time)+0.6*stars(q+7.7,20.,0.22,0.09,time),0.,1.)*0.75*smoothstep(1.15,0.5,q.y));
        float all=0.;
        for (int i=0;i<3;i++) {
            float k=float(i);
            float low=0.56+0.24*k+0.12*sin(q.x*(4.6-0.7*k)+time*(0.42+0.10*k)+k*2.2)+0.05*sin(q.x*9.+time*0.7+k);
            float over=low-q.y;
            float rays=0.62+0.38*noise(vec2(q.x*15.+k*9.+sin(time*0.3+k)*1.5, time*0.5+k));
            float light=(over>0.?exp(-over*(3.6+0.6*k)):exp(over*34.))*rays;
            vec3 tone=mix(highCol, primCol, clamp(over*2.6,0.,1.));
            color+=tone*light*(0.62-0.08*k);
            all+=light;
        }
        for (int i=0;i<2;i++) {
            float k=float(i);
            float ridge=1.24+0.13*k-0.13*abs(fract(q.x*(2.3+k)+0.31+0.37*k)*2.-1.)-0.05*abs(fract(q.x*(6.1+k)+0.2)*2.-1.);
            float land=inside(ridge-q.y);
            color=mix(color, mix(baseCol*0.45,primCol,0.16-0.10*k), land);
            all*=1.-land;
        }
        emissive=clamp(all*0.75, 0., 1.);
    } else if (style<5.5) {
        // Crystal: cut facets that catch the light one after another.
        vec2 at=q*4.6, cell=floor(at);
        float near=9., next=9.;
        vec2 mine=vec2(0.), to=vec2(0.);
        for (int y=-1;y<=1;y++) for (int x=-1;x<=1;x++) {
            vec2 c=cell+vec2(x,y), d=c+0.5+(hash22(c)-0.5)*0.85-at;
            float l=dot(d,d);
            if (l<near) { next=near; near=l; mine=c; to=d; }
            else next=min(next,l);
        }
        float h=hash21(mine+3.7), seam=sqrt(next)-sqrt(near);
        float turn=0.5+0.5*sin(time*0.7+h*6.283+mine.y*0.6);
        float slope=clamp(0.5+dot(to,vec2(0.62,-0.78))*0.9,0.,1.);
        float deep=smoothstep(0.0,1.0,uv.y);
        color=mix(baseCol*0.9, mix(baseCol,primCol,0.35+0.60*deep), 0.25+0.75*h);
        color=mix(color, mix(primCol,highCol,0.5+0.5*slope), (0.10+0.42*turn*turn)*(0.35+0.65*slope));
        float line=exp(-seam*17.);
        color=mix(color, highCol, line*(0.30+0.35*turn));
        float glint=pow(turn,14.)*exp(-dot(to,to)*7.);
        color+=highCol*glint*0.75;
        emissive=clamp(line*0.30+glint+0.18*turn*slope, 0., 1.);
    } else if (ColorModulator.y>=0.) {
        // The own picture: one frame of a sheet, which has smaller copies for a cape that is far away.
        vec2 grid=ColorModulator.zw, size=vec2(textureSize(Logo,0)), cell=size/grid, at=uv*cell;
        float level=clamp(log2(max(max(length(dFdx(at)),length(dFdy(at))),1.))-0.35,0.,3.);
        // Nothing of the next frame may shine in.
        vec2 pad=vec2(0.5*exp2(ceil(level)));
        at=clamp(at,pad,cell-pad)+vec2(mod(ColorModulator.y,grid.x),floor(ColorModulator.y/grid.x))*cell;
        color=textureLod(Logo,at/size,level).rgb;
    } else {
        // It is still on its way, or there is none: plain cloth.
        color=mix(baseCol,primCol,0.45+0.10*step(0.5,fract((q.x+q.y)*4.)));
    }
    // A picture needs no colored cord. Its hem is only sewn, as on a flag.
    bool plain=style>5.5;

    // The edge is folded over and sewn: a cord lies on it, and a row of stitches holds the fold.
    vec2 rim2=vec2(min(uv.x,1.-uv.x), min(uv.y,1.-uv.y)*1.6);
    vec2 bow=max(0.10-rim2,0.);
    // Round corners, as everywhere in the menu.
    bool corner=bow.x>0. && bow.y>0.;
    float hem=corner ? 0.10-length(bow) : min(rim2.x,rim2.y);
    float way=corner ? atan(bow.y,bow.x)*0.10+uv.x+q.y : (rim2.x<rim2.y?q.y:uv.x);
    float close=1.-smoothstep(0.004,0.016,fwidth(way)+fwidth(hem));
    float cordAt=(hem-0.045)/0.012, cord=inside(abs(hem-0.045)-0.012);
    float twist=0.5+0.5*sin(way*330.+cordAt*2.2);
    float seam=inside(abs(hem-0.082)-0.0035)*smoothstep(0.30,0.42,abs(fract(way*34.)-0.5)+0.12)*close;
    if (plain) cord=0.;
    vec3 yarn=plain?color*0.62+0.03:mix(primCol,highCol,0.42);
    color=mix(color, yarn*(0.80+0.20*sqrt(max(1.-cordAt*cordAt,0.)))*mix(1.,0.72+0.42*twist,close), cord*0.92);
    color=mix(color, yarn*0.92, seam*0.85);
    emissive=clamp(max(emissive*step(0.062,hem),cord*0.10),0.,1.);
    // The fold is twice as thick, so its edge shows.
    color*=1.-0.22*close*exp(-abs(hem-0.074)*320.);
    color*=mix(0.80,1.,smoothstep(0.000,0.026,hem));

    // The inner side is a plain lining, through which the picture shines a little.
    float grey=dot(color,vec3(0.30,0.59,0.11));
    vec3 lining=mix(baseCol*0.80+0.02,primCol*0.55,0.22);
    if (faceSide<0.) {
        color=mix(lining, color, 0.16+0.10*grey);
        color=mix(color, yarn*0.75, cord*0.55);
        emissive*=0.18;
    } else if (faceSide==0.) {
        color=mix(yarn,lining,0.35)*0.85;
        emissive=0.;
    }

    // A picture of real cloth: where its width and its length go on the screen.
    vec3 px=dFdx(seen), py=dFdy(seen);
    vec2 ux=dFdx(uv), uy=dFdy(uv);
    vec3 across=px*uy.y-py*ux.y, down=py*ux.x-px*uy.x;
    float turned=ux.x*uy.y-uy.x*ux.y<0.?-1.:1.;
    across=normalize(across*turned+1e-9);
    down=normalize(down*turned+1e-9);

    // Threads as long as one is wider than a pixel. From further away only their irregular shades are left.
    vec2 fine=uv*vec2(132.,211.);
    float width=max(fwidth(fine.x),fwidth(fine.y)), threads=1.-smoothstep(0.30,0.85,width);
    vec2 tilt=vec2(0.);
    float gap=0.;
    if (threads>0. && faceSide!=0.) {
        vec4 cell=twill(fine);
        tilt=cell.xy*0.55*threads;
        gap=cell.z*threads;
        color*=1.+(0.16*cell.w-0.08)*threads;
        color*=1.-0.34*gap;
    }
    if (width<3.) color*=1.+0.075*(noise(uv*vec2(150.,9.))+noise(uv*vec2(8.,230.))-1.)*(1.-smoothstep(1.2,3.,width));
    // It has been worn for a while: scratches, pale places on the backs of the folds, and a hem that is rubbed off here and there.
    if (faceSide!=0.) {
        float px=max(fwidth(q.x),fwidth(q.y));
        vec2 mark=scratches(q,5.,0.62,px)+0.8*scratches(q+vec2(3.7,1.9),9.,0.40,px);
        float rub=smoothstep(0.50,0.78,fbm(q*vec2(5.,3.4)+11.3));
        float edge=hem<0.050?smoothstep(0.050,0.004,hem)*smoothstep(0.42,0.72,noise(vec2(way*26.,hem*60.))):0.;
        float worn=clamp(0.20*rub+0.14*rub*ridge+0.45*edge,0.,0.55);
        vec3 faded=mix(vec3(dot(color,vec3(0.30,0.59,0.11))),color,0.62)*0.92+0.10;
        color=mix(color,faded,worn);
        color=mix(color,faded*1.15+0.12,clamp(mark.x*0.62,0.,1.));
        color*=1.-0.36*mark.y;
    }
    // Small creases, as after a day on the shoulders.
    if (faceSide!=0.) {
        tilt+=falls(q*vec2(9.,5.5))*2.1;
        n=normalize(n+across*tilt.x+down*tilt.y);
    }
    if (dot(n,eye)<0.) n=normalize(n-eye*dot(n,eye)*1.02);

    // Soft light that goes a little around every fold, light that comes through the thin cloth, and shade in the depths.
    vec3 l1=normalize(vec3(-0.35, 0.72, 0.60));
    vec3 l2=normalize(vec3(0.35, 0.68, -0.62));
    float front=clamp((dot(n,l1)+0.28)/1.28,0.,1.), behind=clamp((dot(n,l2)+0.20)/1.20,0.,1.);
    float through=clamp(-dot(n,l2),0.,1.)*0.16;
    float lies=faceSide<0.?1.-ridge:ridge;
    float shade=mix(0.66,1.06,smoothstep(0.05,0.80,lies));
    float diff=(0.46+0.52*front+0.20*behind+through)*mix(1.,shade,ColorModulator.x);
    // Glowing artwork stays bright in the shade, but the cloth can still be seen in it.
    float selfLit=clamp(glowAmt*0.80+emissive*0.50, 0., 0.86);
    color*=mix(diff, 1.04, selfLit);

    // The shine of cloth: a wide soft band across the threads, and the fine down on its surface against the light.
    vec3 h1=normalize(l1+eye);
    float nh=max(0.,dot(n,h1)), away=1.-max(0.,dot(n,eye));
    float ta=dot(h1,across), satin=exp(-2.*ta*ta*3.)*pow(nh,14.);
    float down2=away*away*away;
    vec3 tint=mix(vec3(1.),highCol,0.55);
    color+=shineAmt*(1.-0.6*gap)*(satin*0.17+down2*0.13)*tint*(0.45+0.55*front)*(faceSide<0.?0.45:1.);
    color+=glowAmt*emissive*0.28*highCol;
    color=mix(clamp(color, 0., 1.), vec3(1.,0.,0.), 0.3*hurt);

#ifdef SHOWCASE
    fragColor=vec4(color, 1.);
#else
    vec3 light=textureLod(WorldLight, clamp((lamp+8.)/256., vec2(.03125), vec2(.96875)), 0.).rgb;
    color*=mix(light, vec3(1.), clamp(glowAmt+emissive*0.75, 0., 1.));
    fragColor=apply_fog(vec4(color, 1.), fog_spherical_distance(seen), fog_cylindrical_distance(seen),
            FogEnvironmentalStart, FogEnvironmentalEnd, FogRenderDistanceStart, FogRenderDistanceEnd, FogColor);
#endif
}
