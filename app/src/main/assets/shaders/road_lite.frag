#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// Light mode: only what moves on the road. Everything else is in road_still.frag, drawn once.
varying vec2 vRoad;
varying vec2 vTexR;
varying vec3 vMisc;
uniform sampler2D uTex;
uniform vec3 uTint;
uniform float uSmear;
uniform float uStep;
uniform float uLamp;
uniform float uPool;
void main() {
    float t = vRoad.y;
    float z = vMisc.z;
    vec2 detail = texture2D(uTex, vTexR * 0.5).rg;
    float grain = mix(detail.r, detail.g, uSmear) - 0.5;
    float v = 0.17 + 0.62 * grain / (1.0 + z * 0.075);
    // two dashed dividers, 3 m apart
    float w = 0.07 + 0.006 + z * z * 0.0005;
    float aa = w - 0.07;
    float across = clamp((w - abs(abs(t - 4.25) - 1.5)) / (2.0 * aa), 0.0, 1.0);
    float soft = 0.05 + uStep * 0.5 + z * 0.006;
    float along = clamp((2.0 + soft - abs(mod(vMisc.x, 12.0) - 6.0)) / (2.0 * soft), 0.0, 1.0);
    v = mix(v, 0.98, across * along * (0.80 + 0.5 * grain));
    vec3 c = uTint * v;
    // warm pools under passing street lights
    float q = mod(vMisc.x, 24.0) - 12.0;
    float pool = max(1.0 - q * q * 0.016 - (t - 7.0) * (t - 7.0) * 0.022, 0.0);
    pool = 0.30 + 0.70 * pool * pool;   // a lit street is never dark in between
    c += uLamp * uPool * pool * (c * 1.2 + uTint * 0.40 + 0.035) * vec3(1.35, 0.89, 0.46);
    gl_FragColor = vec4(c, 1.0);
}
