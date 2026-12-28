/**
 * The picture of a block without flicker: the middle of everything that one pixel covers, more points the flatter one looks at it.
 * Near the camera its own pixels stay sharp. Across and down are the derivatives of the place, taken outside of any branch.
 */
vec4 calm(sampler2D blocks,vec2 at,vec2 across,vec2 down) {
    vec2 size=vec2(textureSize(blocks,0));
    float a=dot(across*size,across*size),b=dot(down*size,down*size),most=sqrt(max(a,b));
    vec2 along=a>b?across:down,beside=(a>b?down:across)*.25;
    // All of it in one pixel of the block: then there is nothing to mix.
    vec2 wide=(abs(along)*.5+abs(beside))*size,place=at*size;
    if (floor(place-wide)==floor(place+wide)) return textureLod(blocks,at,0.);
    int n=clamp(int(ceil(most*2.5)),2,12);
    vec4 sum=vec4(0.);
    for (int i=0;i<n;i++) {
        vec2 p=at+along*((float(i)+.5)/float(n)-.5);
        vec4 c=textureLod(blocks,p+beside,0.),e=textureLod(blocks,p-beside,0.);
        sum+=vec4(c.rgb*c.a+e.rgb*e.a,c.a+e.a);
    }
    return vec4(sum.rgb/max(sum.a,1e-4),sum.a/float(2*n));
}