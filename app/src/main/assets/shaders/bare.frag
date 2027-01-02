#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// The ground where the cameras do not reach: the colour of the road, a little darker towards the viewer.
varying vec2 vPx;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uFog;
uniform float uAlpha;
void main() {
    float down = max(vPx.y - 297.0, 0.5);   // below the horizon
    float z = 1481.8 / down;                // as far as the road of world.vert is there
    vec3 c = uTint * mix(0.17, 0.12, clamp(down / 644.0, 0.0, 1.0));
    c = mix(c, uHaze, clamp(1.0 - exp(-z * (0.007 + 0.07 * uFog)), 0.0, 1.0));
    float a = uAlpha * smoothstep(0.0, 14.0, down);
    gl_FragColor = vec4(c * a, a);
}
