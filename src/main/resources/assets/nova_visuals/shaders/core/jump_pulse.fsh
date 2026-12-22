#version 330
#extension GL_ARB_separate_shader_objects : require
layout(location=0) in vec2 local;
layout(location=1) flat in vec4 core;    // RGB, elapsed traversals
layout(location=2) flat in vec4 edge;    // RGB, style
layout(location=3) flat in vec4 wave;    // radius, width, repeats, glow
layout(location=4) flat in vec4 surface; // takeoff fraction, opacity, scale of the plane: positive in the gallery, negative in the studio
layout(location=5) in vec4 model; // atlas UV, contact height and block-aligned height
layout(location=6) flat in float face;
uniform sampler2D Blocks;
layout(location=0) out vec4 fragColor;

const float TAU=6.28318530718;
float bell(float x) { return exp2(-x*x); }
float line(float distance,float halfWidth,float aa) {
    // Projected gradients are steeper than the radial gradient at petal tips.
    aa=clamp(.65*fwidth(distance),aa,5.*aa);
    return (1.-smoothstep(max(0.,halfWidth-aa),halfWidth+aa,abs(distance)))
            *min(1.,halfWidth/max(aa,.00001));
}
float hash(vec2 s) {
    vec3 p=fract(s.xyx*vec3(.1031,.1030,.0973));
    p+=dot(p,p.yzx+33.33);
    return fract((p.x+p.y)*p.z);
}

void main() {
    float radius=wave.x;
    float width=wave.y;
    float glow=wave.w;
    vec2 p=local/radius;
    bool cutout=face>2.5;
    bool wall=face>.5 && !cutout;
    float height=abs(model.z);
    float coverage=1.;
    if(cutout) {
        float a=texture(Blocks,model.xy).a;
        coverage=.72*smoothstep(.10,.52,a);
    }
    // The wave climbs the side of a step and reaches its top continuously.
    float r=length(vec3(p,.77*model.z/radius));
    float aa=max(.0001,.65*fwidth(r));
    vec2 cell=local+surface.xy;
    vec2 tile=floor(cell);
    vec2 grid=wall?vec2(face<1.5?cell.y:cell.x,model.w):cell;
    float pixel=max(.0001,.65*max(fwidth(grid.x),fwidth(grid.y)));
    vec2 q=fract(grid)-.5;
    float blockR=wall||cutout?r:length(vec3(tile+.5-surface.xy,.77*model.z))/radius;
    // Fold the inset around each solid face. Plants only receive light on
    // their actual stems and petals, without drawing the tile frame on them.
    vec2 corner=abs(q)-.411;
    float box=length(max(corner,0.))+min(max(corner.x,corner.y),0.)-.057;
    float fill=cutout?1.:1.-smoothstep(-pixel,pixel,box);
    float border=cutout?0.:line(box,.014*width,pixel);
    float angle=atan(p.y,p.x+.000001);
    float mask=1.-smoothstep(.91,1.,r);
    float hot=0.,blend=0.;
    vec3 tint=vec3(0.);
    bool preview=surface.w>0.;
    if(coverage==0. || height>=2.4 || r>1. || (surface.z==0. && !preview)) discard;

    // Each crest travels continuously, with a short delay between echoes.
    for(int i=0;i<3;i++) {
        float t=core.w-.24*float(i);
        if(float(i)>=wave.z || t<0. || t>=1.) continue;
        // Keep radial travel linear. Only brightness eases out at the rim.
        float front=t;
        float fade=smoothstep(0.,.055,t)*(1.-smoothstep(.78,1.,t))/(1.+.33*float(i));
        float d=r-front;
        float body=0.,spark=0.,aura=0.;
        float mixAmount=.5;
        if(edge.w<.5) {
            // Ripple: glassy wash and two fine edges with moving caustics.
            float w=.012*width;
            float primary=line(d,w,aa);
            float lip=line(d+.056*width,.38*w,aa);
            float caustic=.5+.5*sin(6.*angle+TAU*t+1.3*sin(3.*angle-5.*t));
            float wake=bell((d+.045*width)/(.043*width));
            float litTile=bell((blockR-front)/(.66/radius+.034*width));
            body=.84*primary+.48*lip+(.28+.16*caustic)*wake+.13*litTile*fill;
            spark=primary*(.39+.47*caustic)+.40*lip;
            aura=.46*bell(d/(.048*width))+.17*bell(d/(.14*width));
            mixAmount=clamp(.48-.36*cos(2.*angle+4.8*t)+.23*float(i)-d*2.,0.,1.);
        } else if(edge.w<1.5) {
            // Mosaic: every block peaks independently as the wave reaches it.
            float tileFront=mix(blockR,r,.16+.55*(1.-smoothstep(1.,3.,radius)));
            float delta=tileFront-front;
            float spread=(.045+.39/radius)*width;
            float lit=bell(delta/spread);
            float tail=bell((delta+.09*width)/(.13*width));
            float rim=cutout?0.:bell(box/(.09*width));
            body=fill*(.48*lit+.18*tail)+border*(.91*lit+.40*tail);
            spark=border*(lit+.31*tail)+.18*lit*rim;
            aura=.36*rim*(lit+tail)+.23*bell(d/(.14*width));
            float variation=wall||cutout?.5:hash(tile);
            mixAmount=clamp(.19-delta*3.2+.25*variation+.25*float(i),0.,1.);
        } else if(edge.w<2.5) {
            // Solar: a moving corona with irregular ray lengths and hot nuclei.
            float curl=sin(angle*7.+t*9.+1.4*sin(angle*4.-t*4.));
            float warp=.020*curl+.012*sin(angle*15.-t*11.)+.006*sin(angle*32.+t*6.);
            float f=d+warp*width*smoothstep(.0,.22,front);
            float sector=(angle/TAU+.5)*96.;
            float seed=hash(vec2(floor(sector),float(i)));
            float ray=abs(fract(sector)-.5)*max(.055,r)*TAU/96.;
            float reach=(.028+.18*seed*seed)*width;
            float streak=line(ray,.003+.003*seed,aa)*bell((f+.45*reach)/reach)*smoothstep(.01,.15,r);
            float star=length(vec2(ray,f-reach*.72));
            float fleck=line(star,.0055*width,aa)*smoothstep(.5,.85,seed);
            float flare=bell(f/(.026*width));
            float filament=line(f,.007*width,aa);
            body=.68*flare+.67*filament+.67*streak+.88*fleck;
            spark=.67*filament+.75*fleck+.38*streak;
            aura=.30*bell(f/(.115*width))+.28*bell(star/.024)*seed+.15*streak;
            mixAmount=clamp(.34+.34*curl-f*4.+float(i)*.22,0.,1.);
        } else if(edge.w<3.5) {
            // Vortex: five tapered spiral arms with a rolling highlight at each tip.
            float arc=fract(5.*angle/TAU-1.45*t+.37*float(i));
            float taper=smoothstep(0.,.78,arc)*(1.-smoothstep(.90,1.,arc));
            float curve=r-front*(.48+.55*arc);
            float w=width*(.006+.025*taper)*smoothstep(0.,.25,front);
            float blade=line(curve,w,aa)*taper;
            float sweep=bell(curve/(.066*width))*taper;
            float hair=line(curve+.083*width,.005*width,aa)*taper;
            float bead=length(vec2(curve,(arc-.86)*front*1.26));
            float head=line(bead,.013*width,aa)*smoothstep(.12,.34,front);
            body=.82*blade+.42*sweep+.55*hair+.85*head;
            spark=.57*blade*arc+.36*hair+.9*head;
            aura=.41*sweep+.25*bell(curve/(.14*width))*taper+.42*bell(bead/.055);
            mixAmount=clamp(1.14-arc*1.17-curve*3.+float(i)*.24,0.,1.);
        } else if(edge.w<4.5) {
            // Lotus: two offset crowns unfold from a common center.
            float a=4.*(angle+.28*t+.38*float(i));
            float petal=pow(max(0.,1.-abs(sin(a))),.67);
            float leaf=pow(max(0.,1.-abs(cos(a))),.74);
            float petalD=r-front*(.35+.65*petal);
            float leafD=r-front*(.26+.51*leaf);
            float open=smoothstep(.06,.4,front);
            float outer=line(petalD,.009*width,aa);
            float inner=line(leafD,.0065*width,aa);
            float silk=bell((petalD+.04*width)/(.078*width));
            float vein=line(abs(sin(a))*r,.013*width,aa)*bell((petalD+.17)/.12)*open;
            float dew=line(length(vec2(abs(sin(a))*r*.25,d)),.015*width,aa)*open;
            body=.84*outer+.56*inner+.32*silk+.45*vein+.8*dew;
            spark=.56*outer+.52*inner+.81*dew;
            aura=.34*silk+.31*bell(leafD/(.045*width))+.14*bell(d/.11);
            mixAmount=clamp(.21+.65*petal-.25*leaf+petalD*1.6+.15*float(i),0.,1.);
        } else {
            // Runes: counter-rotating diamond bezel, ticks and interlocking triangles.
            float a=angle+t*.85+float(i)*.23;
            float sector=(angle-.71*t)*24./TAU;
            float along=(fract(sector+.5)-.5)*r*TAU/24.;
            float band=r-front*.91;
            float rhombus=abs(along)+abs(band)-.052*front;
            float jewel=line(rhombus,.0055*width,aa);
            float ticks=line(abs(along)-.093*front,.004*width,aa)*bell(band/.019);
            float rim=line(d,.008*width,aa)+line(r-front*.82,.005*width,aa);
            float tri1=r*cos(mod(a+TAU/6.,TAU/3.)-TAU/6.)-front*.39;
            float tri2=r*cos(mod(a,TAU/3.)-TAU/6.)-front*.39;
            float seal=line(min(abs(tri1),abs(tri2)),.0048*width,aa);
            float nodes=line(length(vec2(r-front*.78,sin(3.*a)*r/3.)),.016*width,aa);
            float detail=smoothstep(.09,.31,front);
            body=.87*rim+(.86*jewel+.61*ticks+.62*seal+.95*nodes)*detail;
            spark=.52*rim+.68*jewel*detail+.85*nodes;
            aura=.29*bell(band/(.095*width))+.17*bell(min(abs(tri1),abs(tri2))/(.026*width));
            mixAmount=clamp(.25+.54*smoothstep(-.11,.03,band)+.18*cos(6.*a)-.38*jewel,0.,1.);
        }
        float strength=(body+aura*glow)*fade;
        tint+=mix(core.rgb,edge.rgb,mixAmount)*strength;
        blend+=strength;
        hot+=spark*fade;
    }
    vec3 rgb=tint/max(blend,.00001);
    float alpha=clamp(blend,0.,1.)*mask*surface.z*coverage*(1.-smoothstep(.45,2.4,height))*(wall?.78:1.);
    rgb=mix(rgb,vec3(1.),min(.8,hot*.83)*max(rgb.r,max(rgb.g,rgb.b)));
    if(preview) {
        // A faint floor fades out inside the preview tile, including its corners.
        float grid=(.045+.095*border)*mask;
        rgb=mix(mix(core.rgb,edge.rgb,.5),rgb,alpha/max(.00001,alpha+grid*(1.-alpha)));
        alpha+=grid*(1.-alpha);
    }
    if(alpha<.001) discard;
    fragColor=vec4(rgb,alpha);
}
