#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// a little darker behind the status row and the buttons. The clock has a shadow of its own instead:
// any shade behind it shows as a dark patch in the sky
varying vec2 vPx;
uniform float uDark;
uniform float uRail;
void main() {
    float top = smoothstep(110.0, 0.0, vPx.y);
    float low = smoothstep(560.0, 941.0, vPx.y);
    float a = (top * 0.12 + low * 0.34) * uDark;
    a = mix(a, 0.52, step(vPx.x, uRail));
    gl_FragColor = vec4(vec3(0.05, 0.07, 0.13) * a, a);
}
