// Everything about one Domain Expansion. Places are blocks from the feet of the one who opens it. See SukunaStage.write.
layout(std140) uniform Sukuna {
    mat4 ToClip;
    vec4 Eye;     // the camera, the depth range of the device
    vec4 Right;   // the axes of the picture, seconds
    vec4 Up;      // , how much wider than high it is
    vec4 Light;   // the light at this place, seconds since the body has burst, below 0 before that
    vec4 Heart;   // the middle of the domain, how far it has grown
    vec4 State;   // how dark the world around is, how much of the domain lies on the bodies, the flash of a heavy cut, how much of everything is there
    vec4 Mode;    // 1 keeps the blocks of the world, how far the domain is cut open at its end, a number of this scene, 1 in the water
    vec4 Core;    // the way to the brightest place of the sky, how wild the cuts are, the height of the water
    vec4 Marks;   // the marks on the skin, the killer, the victim, blood or none
    vec4 Place;   // in the Studio which place it is, from 1, and where the light comes from there
    vec4 Rings[4];   // waves in the water: the middle, how old they are, how strong
    vec4 Planes[9];  // where the body is cut, in sixteenths from its feet: the normal and how far it lies
    vec4 Lines;      // how far the cuts are drawn on the body, counted in cuts, how far they gape, how they glow, 1 out of the own eyes
    vec4 Fire;       // seconds since the pieces have caught fire, below 0 before that, how far the fire has gone out, its light, how far around it something burns
    vec4 Pyre;       // where it burns, how high it gets
    vec4 Pieces[28]; // where the pieces lie, and half of their size, 0 for none
    vec4 Rows[111];
    vec4 Cuts[168];
};
float hash(vec3 p) {
    p=fract(p*0.1031);
    p+=dot(p,p.zyx+31.32);
    return fract((p.x+p.y)*p.z);
}
float hash(float n) { return hash(vec3(n,n*0.37+3.1,n*1.71+7.7)); }
float noise(vec2 p) {
    vec2 i=floor(p),f=p-i;
    f=f*f*(3.0-2.0*f);
    return mix(mix(hash(vec3(i,1.0)),hash(vec3(i+vec2(1.0,0.0),1.0)),f.x),mix(hash(vec3(i+vec2(0.0,1.0),1.0)),hash(vec3(i+1.0,1.0)),f.x),f.y);
}
