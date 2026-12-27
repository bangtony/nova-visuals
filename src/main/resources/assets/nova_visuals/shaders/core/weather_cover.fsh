#version 330
#extension GL_ARB_separate_shader_objects : require
#ifdef WORLD
#include <minecraft:fog.glsl>
uniform sampler2D WorldLight;
#endif
#include <nova_visuals:weather.glsl>
// In a shader pack this is a part of its own program for the blocks, see Seasons. The pack does the light then.
uniform sampler2D Prints;
#ifndef PACK
uniform sampler2D WorldDepth;
#endif
#ifdef WET
uniform sampler2D Scene;
#endif
#ifndef PACK
layout(location=0) out vec4 fragColor;   // multiplied by its opacity
#endif

vec3 light(float lamp,float sky) {
#ifdef PACK
    return vec3(1.0);
#elif defined(WORLD)
    return textureLod(WorldLight,vec2(lamp*16.0+8.0,sky*16.0+8.0)/256.0,0.0).rgb;
#else
    return clamp(Lamp.rgb*(sky/15.0)+vec3(1.0,0.72,0.42)*pow(lamp/15.0,2.0),0.0,1.0);
#endif
}
vec4 done(vec3 color,float alpha,vec3 rel) {
#ifdef WORLD
    vec4 seen=apply_fog(vec4(color/max(alpha,0.0001),alpha),fog_spherical_distance(rel),fog_cylindrical_distance(rel),
            FogEnvironmentalStart,FogEnvironmentalEnd,FogRenderDistanceStart,FogRenderDistanceEnd,FogColor);
    return vec4(seen.rgb*alpha,alpha);
#else
    return vec4(color,alpha);
#endif
}

#ifdef WET
// The rings of the drops in a puddle. Every cell has its own moment.
vec2 rings(vec2 at,float far) {
    vec2 slope=vec2(0.0);
    for (int i=0;i<2;i++) {
        vec2 p=at*(i==0?2.6:3.7)+float(i)*17.3,cell=floor(p);
        float chance=hash(cell+3.0),t=Eye.w*(0.75+0.5*chance)+chance*9.0,round=floor(t);
        t-=round;
        vec2 middle=0.3+0.4*vec2(hash(cell+round*1.7),hash(cell.yx+round*2.3));
        vec2 v=p-cell-middle;
        float l=length(v),r=t*0.42;
        slope+=v/max(l,0.001)*sin((l-r)*38.0)*exp(-abs(l-r)*16.0)*(1.0-t)*(1.0-t);
    }
    return slope*exp(-far*0.07);
}
vec3 heaven(vec3 d) { return mix(Air.rgb*0.90,Above.rgb,smoothstep(0.0,0.7,d.y)); }
// What the picture itself shows at the end of a ray. The last number is how sure that is.
vec4 mirror(vec3 from,vec3 d,float start) {
    float stride=0.35,way=0.12+0.25*start;
    vec3 at=from;
    for (int i=0;i<14;i++) {
        at=from+d*way;
        vec4 clip=ToClip*vec4(at,1.0);
        if (clip.w<=0.05) return vec4(0.0);
        vec2 uv=clip.xy/clip.w*0.5+0.5;
        if (any(lessThan(uv,vec2(0.0))) || any(greaterThan(uv,vec2(1.0)))) return vec4(0.0);
        float depth=texelFetch(WorldDepth,ivec2(uv*Screen.xy),0).r;
        float seen=depth<=0.0?1e5:length(unproject(uv*Screen.xy,depth)),here=length(at);
        if (seen<here && here-seen<0.6+way*0.55) {
            // Halfway back once, which is exact enough for a wet floor.
            at=from+d*(way-stride*0.4);
            clip=ToClip*vec4(at,1.0);
            uv=clip.xy/clip.w*0.5+0.5;
            vec2 edge=smoothstep(vec2(0.0),vec2(0.12),uv)*smoothstep(vec2(0.0),vec2(0.12),1.0-uv);
            return vec4(textureLod(Scene,uv,0.0).rgb,edge.x*edge.y);
        }
        stride*=1.32;
        way+=stride;
    }
    return vec4(0.0);
}
#endif

#ifndef PACK
float at(ivec2 pixel) { return texelFetch(WorldDepth,clamp(pixel,ivec2(0),ivec2(Screen.xy)-1),0).r; }
// The way of the surface to the next pixel. At the edge of a block it looks to the side where the same surface goes on,
// because the depth of a flat surface changes evenly from pixel to pixel.
vec3 along(ivec2 step1,float depth,vec3 rel) {
    ivec2 pixel=ivec2(gl_FragCoord.xy);
    float a=at(pixel-step1),b=at(pixel+step1);
    bool before=false;
    if (abs(a+b-2.0*depth)>depth*0.00002) before=abs(2.0*a-at(pixel-2*step1)-depth)<abs(2.0*b-at(pixel+2*step1)-depth);
    vec2 to=gl_FragCoord.xy+vec2(before?-step1:step1);
    vec3 way=unproject(to,max(before?a:b,1e-7))-rel;
    return before?-way:way;
}
#endif

void main() {
#ifdef PACK
    vec3 rel=Spot,n=Face;
    float far=length(rel);
    if (far>488.0 || Amount.x+Amount.y<=0.0) discard;
    vec3 ray=rel/far;
#else
    float depth=texelFetch(WorldDepth,ivec2(gl_FragCoord.xy),0).r;
    vec3 rel=unproject(gl_FragCoord.xy,max(depth,1e-7));
    float far=length(rel);
    if (depth<=0.0 || far>488.0) discard;
    vec3 ray=rel/far;
    vec3 n=normalize(cross(along(ivec2(1,0),depth,rel),along(ivec2(0,1),depth,rel)));
    if (dot(n,ray)>0.0) n=-n;
#endif
    vec3 p=Eye.xyz+rel;
    // A little way into the block, so that a side belongs to its own column.
    vec3 q=p-n*(0.006+far*0.0005);
    ivec2 cell=ivec2(floor(q.xz));
    Column c=column(cell);
    if (c.kind==0) discard;
    float eps=0.014+far*0.0009;
    bool up=n.y>0.7,side=abs(n.y)<0.45;
    bool leafy=c.kind==2,below=false;
    float top=c.top,lamp=c.lamp;
    if (leafy && p.y<c.ground+eps+((c.bits&2)!=0?2.0:(c.bits&1)!=0?1.0:0.0) && p.y<c.top-float(c.run)+eps) {
        // The ground under a tree.
        below=true;
        leafy=false;
        top=c.ground;
        lamp=c.below;
    }
    if (c.kind>2 && p.y<top+eps) discard;

    // 0 the top of a block, 1 leaves, 2 a plant, 3 the side of a block
    int what=-1;
    float open=1.0,bare=what==3?12.0:15.0;
    if (leafy) {
        if (p.y>top-float(c.run)-eps && p.y<top+eps) what=1;
    } else if (abs(p.y-top)<eps && !side) what=0;
    else if (up && p.y<top && p.y>top-((c.bits&4)!=0?1.0+eps:0.97)) what=0;
    else if (p.y>=top && (c.bits&1)!=0 && p.y<top+((c.bits&2)!=0?2.0:1.0)+eps) what=2;
    else if (side && p.y<top) what=3;
    vec2 f=q.xz-vec2(cell)-0.5;
    if (what<0 && up && p.y<top) {
        // Under an edge. The wind carries a little of it in.
        ivec2 by=ivec2(sign(f));
        float a=step(floor0(cell+ivec2(by.x,0)),p.y+0.1)*smoothstep(0.05,0.5,abs(f.x));
        float b=step(floor0(cell+ivec2(0,by.y)),p.y+0.1)*smoothstep(0.05,0.5,abs(f.y));
        open=max(a,b)*(0.55+0.45*Wind.w);
        if (open<=0.0) discard;
        what=0;
        top=p.y;
        lamp=c.below;
    }
    if (what<0) discard;
    if (what==0) {
        // Under a tree it is thinner, and light goes over from one column to the next without steps.
        vec2 g=q.xz-0.5,o=floor(g),w=g-o;
        float under=0.0,glow=0.0,all=0.0;
        for (int i=0;i<4;i++) {
            ivec2 by=ivec2(i&1,i>>1);
            ivec4 v=ivec4(texelFetch(Ground,(ivec2(o)+by)&1023,0)*65535.0+0.5);
            float part=(by.x==1?w.x:1.0-w.x)*(by.y==1?w.y:1.0-w.y);
            under+=(v.b&7)==2?part:0.0;
            if (abs(float(v.g)/16.0-top)<1.1) {
                glow+=part*float(v.a>>4&15);
                all+=part;
            }
        }
        if (all>0.01) lamp=glow/all;
        under=smoothstep(0.0,1.0,under);
        open*=1.0-0.42*under;
        bare=mix(15.0,12.6,under);
    }
    // Lamps melt it.
    float warm=smoothstep(10.5,13.5,lamp);

    // Corners between blocks are darker, also with snow on them.
    float shade=1.0;
#ifndef PACK
    if (what==0) {
        ivec2 by=ivec2(sign(f));
        vec2 near=smoothstep(0.08,0.5,abs(f));
        vec3 high=vec3(floor0(cell+ivec2(by.x,0)),floor0(cell+ivec2(0,by.y)),floor0(cell+by));
        vec3 wall=smoothstep(vec3(0.3),vec3(0.9),high-top)*(1.0-smoothstep(vec3(2.4),vec3(5.0),below?vec3(9.0):high-top)*0.4);
        shade=1.0-0.30*max(max(wall.x*near.x,wall.y*near.y),wall.z*near.x*near.y);
    }
#endif

#ifdef WET
    float wet=Amount.z*(1.0-0.75*warm);
    if (what==1 || what==2) {
        fragColor=done(vec3(0.0),0.16*wet,rel);
        return;
    }
    if (what==3) {
        // Water runs down in uneven stripes, and less of it the deeper one looks.
        vec2 outside=p.xz+n.xz*0.05;
        float free=step(floor0(ivec2(floor(outside))),p.y+0.1);
        float along=abs(n.x)>abs(n.z)?p.z:p.x;
        float run=smoothstep(0.35,0.75,noise(vec2(along*0.21,p.y*0.016+float(abs(n.x)>abs(n.z)?cell.x:cell.y)*0.37)).g);
        fragColor=done(vec3(0.0),wet*free*(0.14+0.16*run*exp(-(top-p.y)*0.28)),rel);
        return;
    }
    vec4 patches=noise(q.xz/27.0),finer=noise(q.zx/5.3);
    float damp=wet*open;
    float dark=damp*mix(0.30,0.42,finer.g);
    // Water gathers in hollows and runs off at an edge.
    ivec2 by=ivec2(sign(f));
    vec2 rim=smoothstep(0.18,0.46,abs(f));
    float off=max(step(floor0(cell+ivec2(by.x,0)),top-0.2)*rim.x,step(floor0(cell+ivec2(0,by.y)),top-0.2)*rim.y);
    float level=patches.r*0.66+finer.r*0.34-0.42*off;
    float pool=Amount.w*wet*mix(0.4,1.0,open)*smoothstep(0.0,0.045,level-mix(0.80,0.515,Amount.w*wet));
    pool*=step(0.55,open);
    vec3 up3=vec3(0.0,1.0,0.0);
    vec2 rippled=pool>0.02 && far<34.0?rings(q.xz,far)*0.10:vec2(0.0);
    vec3 m=normalize(up3+vec3(rippled.x,0.0,rippled.y)*pool+(1.0-pool)*0.16*vec3(finer.r-0.5,0.0,finer.b-0.5));
    float facing=1.0-max(dot(m,-ray),0.0);
    float shine=mix(0.10*damp,1.0,pool)*(0.045+0.955*pow(facing,4.2))+0.10*pool;
    vec3 d=reflect(ray,m);
    d.y=abs(d.y);
    vec3 sky=light(0.0,15.0);
    vec3 back=heaven(d)*(0.4+0.6*shade);
    if (pool>0.05 && far<90.0) {
        vec4 found=mirror(rel+vec3(0.0,0.02,0.0),d,min(far*0.05,1.0));
        back=mix(back,found.rgb,found.a);
    }
    // Lamps lie on wet ground as a warm shine.
    back+=light(lamp,0.0)*0.25*pool;
    dark=mix(dark,0.52*damp,pool);
    shine=clamp(shine,0.0,1.0);
    fragColor=done(back*shine,1.0-(1.0-dark)*(1.0-shine),rel);
#else
    vec3 lit=light(lamp,bare);
    vec3 snow=vec3(0.945,0.965,1.0);
    float amount=Amount.x;
    if ((c.bits&8)!=0) amount=1.0;
    if (what==1 || what==2) {
        // On leaves it lies in whole patches of pixels, with clean leaves between them. The patches grow from their middle.
        vec3 grid=floor((p+n*0.02)*16.0);
        // The two planes of a plant stand across the grid, so they only know one way.
        vec2 flat2=what==2?vec2(grid.x,grid.y):abs(n.y)>0.6?grid.xz:abs(n.x)>abs(n.z)?vec2(grid.z,grid.y):vec2(grid.x,grid.y);
        float plane=what==2?float(cell.y)*0.31:abs(n.y)>0.6?grid.y*0.0231:abs(n.x)>abs(n.z)?grid.x*0.0231:grid.z*0.0231;
        float each=hash(flat2+plane*17.0),calm=smoothstep(26.0,70.0,far);
        vec2 place=flat2*vec2(0.0270,0.0294)+plane*vec2(0.43,0.71);
        float clump=mix(noise0(place).r+0.11*(each-0.5),textureLod(Noise,place,5.0).r,calm);
        float least,grown=Amount.y;
        if (what==1) {
            vec2 outside=p.xz+n.xz*0.05;
            float free=n.y>0.6?step(top-0.1,p.y):step(roof(ivec2(floor(outside))),p.y+0.05);
            // Much on top, less at the sides and the deeper one looks, nothing from below.
            least=n.y>0.6?mix(0.45,0.24,free):n.y<-0.4?2.0:mix(0.55,0.465,free)+min(0.035*max(top-p.y-1.0,0.0),0.16);
            least-=0.10*Wind.w*max(dot(n.xz,-normalize(Wind.xy+0.001)),0.0);
        } else {
            least=0.56-0.20*clamp(p.y-top,0.0,1.0);
            grown=amount*open;
        }
        float white=smoothstep(0.0,0.02+0.30*calm,clump-mix(1.0,least,grown)+0.15*calm)*(1.0-warm);
        if (white<0.004) discard;
        float tone=(n.y>0.6?0.97:0.88)-0.05*floor(each*3.0)/2.0;
        fragColor=done(snow*lit*tone*white*0.97,white*0.97,rel);
        return;
    }
    // Snow has the pixels of the blocks, sixteen on every side. Far away they become one even surface.
    float calm=smoothstep(22.0,64.0,far),soft=0.03+0.30*calm;
    if (what==3) {
        // The snow of the top hangs over the edge, and a blizzard throws it at the wall.
        vec2 outside=p.xz+n.xz*0.05;
        float beside=floor0(ivec2(floor(outside)));
        bool alongZ=abs(n.x)>abs(n.z);
        vec2 dot2=floor(vec2(alongZ?p.z:p.x,p.y)*16.0+0.001);
        float wall=float(alongZ?cell.x:cell.y),each=hash(dot2*vec2(1.0,0.37)+wall*1.7);
        float low=(top-p.y)*16.0;
        float drop=hash(vec2(dot2.x,wall+floor(top)*3.0))*1.7+2.2*noise0(vec2(dot2.x*0.021,wall*0.37+top*0.11)).r;
        float hang=beside<=top-0.03?floor(drop*smoothstep(0.10,0.85,amount)+0.35):0.0;
        float white=low<hang?1.0:0.0;
        float tone=low>hang-1.0?0.82:0.90;
        if (Wind.w>0.0 && beside<=p.y+0.1) {
            float hit=max(dot(n.xz,-normalize(Wind.xy+0.001)),0.0);
            vec4 s=noise0(vec2(dot2.x*0.0106,dot2.y*0.0081+wall*0.37));
            white=max(white,Wind.w*amount*smoothstep(0.56,0.56+soft,s.r*0.75+0.25*s.g+0.20*hit-0.05+0.22*(mix(each,0.5,calm)-0.5)));
        }
        white*=1.0-warm;
        if (white<0.004) discard;
        fragColor=done(snow*lit*(tone+0.05*floor(each*3.0)/2.0)*white,white,rel);
        return;
    }
    // The ground. Footprints are pressed into it pixel by pixel.
    vec2 dot2=floor(q.xz*16.0),at=(dot2+0.5)/16.0;
    float each=mix(hash(dot2),0.5,calm);
    int print=0;
    float empty=0.0;
    if (Trace.x>0.0 && far<30.0) {
        vec4 here=textureLod(Prints,q.xz/64.0,0.0);
        if (here.b>0.0) {
            float gone=clamp((Trace.z-here.b)/Trace.y,0.0,1.0);
            if (here.a>0.5) empty=1.0-gone;
            else if (here.r>0.5+0.3*gone && far<20.0+9.0*each && each>gone*1.25-0.25) {
                // New snow fills it pixel by pixel. One sees its floor, or the wall across from the camera.
                float deep=here.g*(0.035+0.085*amount)*(1.0-0.6*gone);
                print=textureLod(Prints,(q.xz+ray.xz/max(-ray.y,0.12)*deep)/64.0,0.0).r>0.5?1:2;
            }
        }
    }
    float lod=max(0.0,log2(far*0.36/9.7));
    vec4 broad=textureLod(Noise,at/41.0,max(0.0,lod-2.0)),mid=textureLod(Noise,at/9.7+broad.g*0.11,lod);
    // It begins in patches, and they grow together.
    float late=mid.r*0.55+broad.r*0.30+each*0.24-0.05+empty*1.6;
    float cover=smoothstep(0.0,soft,amount*1.05*mix(1.0,open,0.85)-late*0.80-0.09);
    cover*=1.0-warm;
    if (cover<0.004) discard;
    float tone=0.925+0.055*floor(each*4.0)/3.0+0.05*(mid.g-0.5);
    if (print>0 && cover>0.4) {
        // Trodden down to the ground, which shines through a little.
        float wall=print==2?1.0:0.0,alpha=mix(0.80,0.96,wall);
        fragColor=done(mix(vec3(0.285,0.325,0.330)*(0.93+0.14*floor(each*3.0)/2.0),vec3(0.150,0.180,0.205),wall)*lit*shade*alpha,alpha,rel);
        return;
    }
    vec3 color=mix(vec3(0.84,0.90,0.98),vec3(1.0),clamp(tone,0.0,1.0))*snow*clamp(tone,0.35,1.0);
    fragColor=done(color*lit*shade*cover,cover,rel);
#endif
}
