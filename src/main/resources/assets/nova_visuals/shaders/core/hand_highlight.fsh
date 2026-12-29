#version 330
#extension GL_ARB_separate_shader_objects : require

// Puts the hands onto the picture, with light behind them. See HandHighlight.
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat; // [0] the color and the strength, [1] width of the outline in pixels of the layer, glow, fill, only the light, [2] middle and direction of the box with light, [3] half of its sides, shape of the screen
    vec4 Pixel;      // one pixel of the picture, one of the layer
    vec3 ModelOffset;
};
uniform sampler2D HandsLayer;
uniform sampler2D Mask;
layout(location=0) out vec4 fragColor;

const vec2 AROUND[16]=vec2[16](vec2(1.0,0.0),vec2(0.924,0.383),vec2(0.707,0.707),vec2(0.383,0.924),vec2(0.0,1.0),vec2(-0.383,0.924),
    vec2(-0.707,0.707),vec2(-0.924,0.383),vec2(-1.0,0.0),vec2(-0.924,-0.383),vec2(-0.707,-0.707),vec2(-0.383,-0.924),vec2(0.0,-1.0),
    vec2(0.383,-0.924),vec2(0.707,-0.707),vec2(0.924,-0.383));

// Cubic B-spline reconstruction with four bilinear samples. Use the same
// smooth surface for the halo and its gradient when the mask is enlarged.
vec4 smoothMask(vec2 uv) {
    vec2 size=vec2(textureSize(Mask,0));
    vec2 f=fract(uv*size-.5),g=1.-f;
    vec2 a=g*g*g/6.,b=(4.-6.*f*f+3.*f*f*f)/6.;
    vec2 c=(4.-6.*g*g+3.*g*g*g)/6.,d=f*f*f/6.;
    vec2 lo=uv-(f+a/(a+b))/size,hi=uv+(g+d/(c+d))/size;
    vec2 weight=c+d;
    return mix(mix(textureLod(Mask,lo,0.),textureLod(Mask,vec2(hi.x,lo.y),0.),weight.x),
               mix(textureLod(Mask,vec2(lo.x,hi.y),0.),textureLod(Mask,hi,0.),weight.x),weight.y);
}

void main() {
    vec2 uv=gl_FragCoord.xy*Pixel.xy;
    vec4 mask=textureLod(Mask,uv,0.0);
    if (max(mask.b,max(mask.r,mask.g))<.004 && (TextureMat[3].w<.5 || textureLod(HandsLayer,uv,0.).a==0.)) discard;
    if (min(mask.r,mask.g)<1.) mask=smoothMask(uv);
    float soft=mask.r;
    vec4 hand=textureLod(HandsLayer,uv,0.0);
    vec2 dx=vec2(Pixel.z,0.0),dy=vec2(0.0,Pixel.w);
    hand=hand*0.72+0.07*(textureLod(HandsLayer,uv-dx,0.0)+textureLod(HandsLayer,uv+dx,0.0)+textureLod(HandsLayer,uv-dy,0.0)+textureLod(HandsLayer,uv+dy,0.0));
    vec3 color=TextureMat[0].rgb;
    float strength=TextureMat[0].w,width=TextureMat[1].x,behind=0.0;
    if (hand.a<0.999) {
        if (TextureMat[1].y>0.0) {
            // Half of the blurred shape lies outside. The light ends softly, without a border.
            float g=clamp(soft*1.9,0.0,1.0);
            behind=g*g*(1.6-0.6*g)*0.85*strength;
        }
        if (width>0.0) {
            float line=0.0;
            for (int i=0;i<16;i++) line=max(line,textureLod(HandsLayer,uv+AROUND[i]*width*Pixel.zw,0.0).a);
            if (width>2.5) for (int i=0;i<16;i+=2) line=max(line,textureLod(HandsLayer,uv+AROUND[i]*width*0.5*Pixel.zw,0.0).a);
            behind=max(behind,line*(0.35+0.65*strength));
        }
    }
    vec3 glowColor=color;
    if (TextureMat[3].w>.5 && hand.a<.999) {
        // The actual hand layer includes both hands, held items and custom
        // animations. Only the light left behind follows the older poses.
        vec2 stepUV=2./vec2(textureSize(Mask,0));
        vec2 grad=vec2(smoothMask(uv-vec2(stepUV.x,0.)).r-smoothMask(uv+vec2(stepUV.x,0.)).r,
                       smoothMask(uv-vec2(0.,stepUV.y)).r-smoothMask(uv+vec2(0.,stepUV.y)).r);
        vec2 n=grad*inversesqrt(dot(grad,grad)+.0001);
        vec2 lag=ModelOffset.xy;
        float angle=.39+2.7*lag.x+1.9*lag.y;
        vec2 axis=vec2(cos(angle),sin(angle));
        vec2 p=uv*vec2(TextureMat[3].z,1.);
        float arc=dot(n,axis);
        float focus=.5+.5*cos(dot(p,vec2(18.,-16.))+lag.x*6.-lag.y*5.);
        float flare=smoothstep(.35,1.,abs(arc))*(.36+.64*focus);
        float bloom=smoothstep(.008,.53,soft);
        float edge=smoothstep(.31,.55,soft);
        float leading=smoothstep(.018,.28,soft-mask.g);
        float wake=max(mask.g-soft,0.);
        float sweep=leading*sqrt(bloom);
        float live=bloom*flare*1.52+edge*.18;
        behind=max(behind*(.04+.48*flare),strength*(max(live,sweep)+.58*wake));
        glowColor=mix(color,vec3(1.),.08+.68*max(edge*flare,sweep));
    }
    // Subtract the current pose, so a held blade and the stationary
    // off-hand cannot paint a trail. Keep the effect behind the item.
    if (mask.b>.005 && hand.a<.999) {
        float clear=1.-smoothstep(.015,.54,soft);
        // Emphasise the edge traced by the tip. Leave the centre of a
        // broad swing transparent, especially where it crosses the sight.
        vec2 tap=3./vec2(textureSize(Mask,0));
        vec2 slope=vec2(textureLod(Mask,uv+vec2(tap.x,0.),0.).b-textureLod(Mask,uv-vec2(tap.x,0.),0.).b,
                        textureLod(Mask,uv+vec2(0.,tap.y),0.).b-textureLod(Mask,uv-vec2(0.,tap.y),0.).b);
        float rim=smoothstep(.06,.68,length(slope));
        float aim=smoothstep(.01,.085,length((uv-.5)*vec2(TextureMat[3].z,1.)));
        float sweep=clear*strength*smoothstep(.015,.85,mask.b)*(.28+.72*aim);
        float front=clear*mask.a;
        glowColor=mix(glowColor,mix(color,vec3(1.),.14+.5*rim+.26*front),sweep);
        behind=1.-(1.-behind)*(1.-sweep*(.16+.14*front+.55*rim));
    }
    // One hand of two: the light ends a little beside it.
    vec2 at=(uv*2.0-1.0)*vec2(TextureMat[3].z,1.0)-TextureMat[2].xy,to=TextureMat[2].zw;
    vec2 inside=1.0-smoothstep(TextureMat[3].xy+0.04,TextureMat[3].xy+0.08,abs(vec2(dot(at,to),at.y*to.x-at.x*to.y)));
    behind*=inside.x*inside.y;
    float shape=hand.a,veil=0.0;
    if (TextureMat[1].z>0.0 && shape>0.0) {
        // A veil that gets brighter towards the edges.
        float edge=1.0-smoothstep(0.45,1.0,soft);
        veil=(0.22+0.55*edge)*strength;
        hand.rgb=mix(hand.rgb,color*shape,veil);
    }
    if (TextureMat[1].w>0.5) hand=vec4(color,1.0)*shape*veil;
    float noise=fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453)-0.5;
    behind=clamp(behind+noise/255.0*step(0.002,behind),0.0,1.0);
    fragColor=hand+(1.0-shape)*behind*vec4(glowColor,1.0);
}
