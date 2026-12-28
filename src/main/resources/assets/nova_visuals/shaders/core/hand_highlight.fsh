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

void main() {
    vec2 uv=gl_FragCoord.xy*Pixel.xy;
    float soft=textureLod(Mask,uv,0.0).r;
    // Most of the screen is far from the hands.
    if (soft<0.004) discard;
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
    fragColor=hand+(1.0-shape)*behind*vec4(color,1.0);
}
