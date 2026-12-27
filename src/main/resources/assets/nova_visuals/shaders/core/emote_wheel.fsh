#version 330
#extension GL_ARB_separate_shader_objects : require
#include <minecraft:dynamictransforms.glsl>
// Blurred background from TrackerGlass, and sector/label atlas with premultiplied alpha.
// Art layout (512x768):
//   [0..512, 0..512]   -> wheel icons / '+' / short captions aligned to un-popped center (256, 256)
//   [0..512, 512..768] -> center readout strip: 2 cols x 5 rows, each cell 256x51 (index 0..9)
uniform sampler2D InSampler;
uniform sampler2D Art;
layout(location=0) out vec4 fragColor;

float hoverAt(int i) {
    return i<4?TextureMat[0][i]:TextureMat[1][i-4];
}

float sdSector(vec2 p,float mid,float halfSpan,float rIn,float rOut,float gapHalf,float cornerR) {
    vec2 dir=vec2(cos(mid),sin(mid));
    vec2 perp=vec2(-dir.y,dir.x);
    vec2 q=vec2(dot(p,dir),abs(dot(p,perp)));
    vec2 nSide=vec2(-sin(halfSpan),cos(halfSpan));
    float dSide=dot(q,nSide)+gapHalf;
    float rad=length(q);
    float dRing=max(rad-rOut,rIn-rad)+cornerR;
    float dCut=dSide+cornerR;
    return length(max(vec2(dRing,dCut),0.))+min(max(dRing,dCut),0.)-cornerR;
}

vec4 sampleArt(vec2 at) {
    vec2 texSize=vec2(512.,768.);
    vec2 extent=1./texSize;
    vec4 s=vec4(0.);
    for(int i=0;i<4;i++) s+=textureLod(Art,at+(vec2(i&1,i>>1)-.5)*.5*extent,0.)*.25;
    return s;
}

void main() {
    vec4 geom=ModelViewMat[0];   // centerX, centerY, outerR, innerR
    vec4 cfg=ModelViewMat[1];    // count, gapHalf, cornerR, progress
    vec4 screen=ModelViewMat[2]; // screenW, screenH, light, rim
    vec4 style=ModelViewMat[3];  // accentR, accentG, accentB, blurOn
    vec4 lay=TextureMat[2];      // angleOffset, halfSpan, popPx, artSpanPx
    vec4 label=TextureMat[3];    // labelCell, labelAlpha, playing, scalePx

    vec2 p=vec2(gl_FragCoord.x,screen.y-gl_FragCoord.y)-geom.xy;
    float progress=cfg.w;
    if(progress<=.002) discard;

    float light=screen.z;
    float rim=screen.w;
    vec3 accent=style.rgb;
    float blurOn=style.a;
    int count=int(cfg.x+.5);

    vec3 bg=vec3(0.);
    bool bgSampled=false;
    vec4 outColor=vec4(0.);

    // Subtle open scale matching Nova motion.
    float scale=mix(.91,1.,progress);
    vec2 ps=p/scale;

    float baseIn=geom.w;
    float baseOut=geom.z;
    float maxSearch=baseOut+lay.z+4.;
    if(length(ps)<=maxSearch) {
        for(int i=0;i<8;i++) {
            if(i>=count) break;
            float h=hoverAt(i);
            float mid=lay.x+float(i)*(6.2831853/float(count));
            vec2 dir=vec2(cos(mid),sin(mid));
            vec2 pi=ps-dir*(h*lay.z);
            float d=sdSector(pi,mid,lay.y,baseIn,baseOut,cfg.y,cfg.z);
            float cov=clamp(.5-d,0.,1.);
            if(cov<=.001) continue;

            if(!bgSampled) {
                bgSampled=true;
                if(blurOn>.5) {
                    bg=texture(InSampler,gl_FragCoord.xy/screen.xy).rgb;
                    bg+=(fract(52.982*fract(dot(gl_FragCoord.xy,vec2(.06711056,.00583715))))-.5)/255.;
                }
            }
            vec3 tint=mix(vec3(.078,.082,.105),vec3(.965,.970,.995),light);
            float opacity=mix(.68,.78,light);
            vec3 c=blurOn>.5?mix(bg,tint,opacity):mix(tint*.9,tint,light);
            // Calm vertical top sheen + subtle hover brighten.
            float sheen=(1.-clamp((pi.y+baseOut)/(baseOut*2.),0.,1.))*.045;
            c+=vec3(sheen)*(1.-light*.5)+vec3(mix(.04,-.03,light)*h);
            // Soft accent fill (0x1e..0x30) + crisp 2.2 px accent border on hover (STYLE.md).
            float fillAlpha=mix(.20,.26,light)*h;
            c=mix(c,accent,fillAlpha);
            float edgeBand=clamp(.5+d+1.15*label.w,0.,1.);
            float accentBand=clamp(.5+d+2.4*label.w,0.,1.)*h;
            float baseRim=mix(rim,-rim,light);
            c=mix(c+vec3(edgeBand*baseRim),accent,accentBand*.92);

            // Sample icon & caption from the un-popped sector atlas region so it moves seamlessly with the arc.
            vec2 artUV=vec2((pi.x/lay.w+.5),((pi.y/lay.w+.5)*512./768.));
            vec4 art=(artUV.x>=0. && artUV.x<=1. && artUV.y>=0. && artUV.y<=512./768.)?sampleArt(artUV):vec4(0.);
            // Brighten/tint art subtly on hover.
            vec3 artRgb=mix(art.rgb,art.rgb*(1.-.18*h)+accent*(.18*h*art.a),h);
            vec3 sectorRgb=c*(1.-art.a)+artRgb;
            float a=cov*progress;
            outColor=vec4(sectorRgb*a+outColor.rgb*(1.-a),a+outColor.a*(1.-a));
        }
    }

    // Center readout pill inside the hollow ring (only visible when hovering a sector or while an emote plays).
    float labelAlpha=label.y*progress;
    if(labelAlpha>.003 && label.x>=0.) {
        vec2 halfPill=ColorModulator.xy*.5;
        float pr=halfPill.y;
        vec2 q=abs(ps)-halfPill+pr;
        float d=length(max(q,0.))+min(max(q.x,q.y),0.)-pr;
        float cov=clamp(.5-d,0.,1.);
        if(cov>.001) {
            if(!bgSampled && blurOn>.5) {
                bg=texture(InSampler,gl_FragCoord.xy/screen.xy).rgb;
            }
            vec3 tint=mix(vec3(.062,.066,.090),vec3(.980,.982,1.),light);
            vec3 c=blurOn>.5?mix(bg,tint,mix(.72,.84,light)):tint;
            float centerH=ColorModulator.z;
            c=mix(c,accent,.16*centerH);
            float rimEdge=clamp(.5+d+1.1*label.w,0.,1.);
            float accentEdge=clamp(.5+d+2.0*label.w,0.,1.)*centerH;
            c=mix(c+vec3(rimEdge*mix(rim,-rim,light)),accent,accentEdge*.85);

            int cell=int(label.x+.5);
            float col=float(cell%2);
            float row=float(cell/2);
            // Sample at exact 1:1 art aspect ratio so center text is never squashed horizontally.
            float pxPerArt=ColorModulator.y/51.;
            vec2 cellPx=ps/pxPerArt+vec2(128.,25.5);
            vec4 art=(cellPx.x>=0. && cellPx.x<=256. && cellPx.y>=0. && cellPx.y<=51.)
                    ?sampleArt(vec2((col*256.+cellPx.x)/512.,(512.+row*51.+cellPx.y)/768.))
                    :vec4(0.);
            vec3 pillRgb=c*(1.-art.a)+art.rgb;
            float a=cov*labelAlpha;
            outColor=vec4(pillRgb*a+outColor.rgb*(1.-a),a+outColor.a*(1.-a));
        }
    }

    if(outColor.a<=.002) discard;
    fragColor=vec4(outColor.rgb/max(outColor.a,.0001),outColor.a);
}
