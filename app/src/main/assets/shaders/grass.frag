#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vRoad;
varying vec2 vTexR;
varying vec3 vMisc;
uniform sampler2D uTex;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uFog;
uniform float uSmear;
void main() {
    // on the edge of a triangle, antialiasing can look past the horizon
    float z = vMisc.z > 0.0 ? min(vMisc.z, 2000.0) : 2000.0;
    vec2 d = texture2D(uTex, vTexR * 0.5).rg;
    float grain = (mix(d.r, d.g, uSmear) - 0.5) / (1.0 + z * 0.02);
    float stain = texture2D(uTex, vTexR / vec2(24.0, 12.0)).b - 0.5;
    float v = clamp(0.45 + 1.5 * grain + 1.1 * stain, 0.0, 1.0);
    vec3 c = mix(vec3(0.10, 0.15, 0.04), vec3(0.34, 0.40, 0.13), v);
    // gravel next to the tarmac
    c = mix(vec3(0.34, 0.31, 0.27) * (1.0 + grain), c, smoothstep(9.1, 9.5, vRoad.y + stain * 0.5));
    c *= uTint;
    gl_FragColor = vec4(mix(c, uHaze, clamp(1.0 - exp(-z * (0.006 + 0.07 * uFog)), 0.0, 0.72 + 0.28 * uFog)), 1.0);
}
