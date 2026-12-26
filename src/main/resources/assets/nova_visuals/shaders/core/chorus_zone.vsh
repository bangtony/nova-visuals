#version 330
#extension GL_ARB_separate_shader_objects : require

layout(std140) uniform Projection { mat4 ProjMat; };
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    // The player and the time. The own color and the opacity. How far the tiles have come out, how much of
    // the colors goes by the chance and how much is the own one, and the border. How much of the tiles is shown.
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
layout(location=0) in vec3 Position;
layout(location=1) in vec4 Color; // from which height to which one a jump ends here, and whether there is room above
layout(location=2) in vec4 Face;
layout(location=3) in vec4 Look;  // 1 at first: a wall of the border around the player
layout(location=0) out vec3 spot;       // from the player
layout(location=1) out vec4 face;
layout(location=2) flat out vec4 tile;  // the chance, how much is shown, how far out it has come, a wall

float height(float part) { return part*255.0/7.0-18.0; }

void main() {
    vec3 me=TextureMat[0].xyz;
    face=Face;
    vec3 place=Position;
    if (Look.r>0.5) {
        place+=me;
        tile=vec4(0.0, TextureMat[2].w*clamp((TextureMat[2].x-7.0)/4.0,0.0,1.0), 1.0, 1.0);
    } else {
        vec3 middle=vec3(Position.x-Face.x+0.5*Face.z, Position.y, Position.z-Face.y+0.5*Face.w);
        // The part of the block that the jump can reach, along each side.
        vec2 inner=clamp(8.5-abs(middle.xz-me.xz),0.0,1.0);
        float edge=inner.x*inner.y;
        float reach=clamp(min(height(Color.g),me.y+8.0)-max(height(Color.r),me.y-8.0),0.0,16.0)/16.0;
        float open=clamp((TextureMat[2].x-length(middle-me))/2.6,0.0,1.0);
        open=open*open*(3.0-2.0*open);
        tile=vec4(reach*Color.b, smoothstep(0.0,0.5,edge)*smoothstep(0.0,0.05,reach)*open*TextureMat[3].x, open, 0.0);
        place=mix(middle,Position,mix(0.45,1.0,open)*mix(0.70,1.0,edge));
    }
    spot=place-me;
    gl_Position=ProjMat*(ModelViewMat*vec4(place+ModelOffset,1.0));
}