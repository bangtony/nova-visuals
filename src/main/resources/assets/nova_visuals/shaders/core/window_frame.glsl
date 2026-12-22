// The outline of a window. It always covers whole pixels, so it is equally bright on every side at any size.

// Pixels from one side, positive inside. While a window moves in, its sides may lie between two pixels.
float frameSide(float frag,float inside,float slope,bool still) {
    float at=frag-inside/slope;
    // Round a little towards the inside. Exactly half a pixel is common in a centered window.
    if (still) at=slope>0.0?floor(at+0.5127):ceil(at-0.5127);
    return (frag-at)*sign(slope);
}
// Signed distance in pixels, negative inside. "low" and "high" are the distances from both pairs of sides
// in any unit, "slope" is their change per pixel.
float frameEdge(vec2 low,vec2 high,vec2 slope,float radius,bool still) {
    vec2 a=vec2(frameSide(gl_FragCoord.x,low.x,slope.x,still),frameSide(gl_FragCoord.y,low.y,slope.y,still));
    vec2 b=vec2(frameSide(gl_FragCoord.x,high.x,-slope.x,still),frameSide(gl_FragCoord.y,high.y,-slope.y,still));
    vec2 q=radius-min(a,b);
    return length(max(q,0.0))+min(max(q.x,q.y),0.0)-radius;
}
float frameLine() { return max(1.0,floor(ScreenSize.y/1080.0)); }
