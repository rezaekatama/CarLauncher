#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// uKind 0 = kerb (black/white blocks), 1 = pavement, 2 = barrier, 3 = lamp post, 4 = guard rail
varying vec2 vRoad;
varying vec2 vTexR;
varying vec3 vMisc;
uniform sampler2D uTex;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uKind;
uniform float uFog;
uniform float uLamp;
uniform float uStep;
void main() {
    float s = vMisc.x;
    float h = vMisc.y;
    float z = vMisc.z;
    float soft = 0.03 + uStep * 0.5 + z * 0.012;
    float grain = texture2D(uTex, vTexR * vec2(0.12, 0.5)).b;
    float v;
    float cover = 1.0;
    if (uKind < 0.5) {
        float d = abs(mod(s, 2.0) - 1.0);
        v = mix(0.14, 0.80, smoothstep(0.5 - soft, 0.5 + soft, d)) + (grain - 0.5) * 0.25;
    } else if (uKind < 1.5) {
        v = 0.42 + (grain - 0.5) * 0.3;
    } else if (uKind < 2.5) {
        float d = abs(mod(s, 4.0) - 2.0);
        float joint = smoothstep(0.04 + soft, 0.0, d) * 0.035 / (0.035 + soft * 0.25);
        v = 0.50 + (grain - 0.5) * 0.30 + 0.10 * smoothstep(0.62, 0.66, h);
        v *= 1.0 - 0.55 * joint;
        v *= 0.62 + 0.38 * smoothstep(0.1, 0.45, h);
    } else if (uKind < 3.5) {
        v = 0.22;
    } else {
        // a folded steel beam on posts, 4 m apart; the ground shows through below it
        float aa = 0.004 + z * 0.0007;
        float beam = smoothstep(0.24 - aa, 0.24 + aa, h) * smoothstep(0.46 + aa, 0.46 - aa, h);
        float fold = abs(fract((h - 0.24) * 9.1) - 0.5) * 2.0;
        float d = abs(mod(s, 4.0) - 2.0);
        float post = smoothstep(0.07 + soft, 0.07 - soft, d) * 0.12 / (0.12 + uStep * 0.6) * step(h, 0.4);
        v = mix(0.30, 0.50 + 0.34 * fold + (grain - 0.5) * 0.2, beam);
        cover = max(beam, post);
    }
    vec3 c = uTint * v;
    float q = mod(s, 24.0) - 12.0;
    c += uLamp * v * exp(-q * q * 0.03) * vec3(1.0, 0.66, 0.34) * 0.45;
    float hz = clamp(1.0 - exp(-z * (0.012 + 0.07 * uFog)), 0.0, 1.0);
    gl_FragColor = vec4(mix(c, uHaze, hz), 1.0) * cover;
}
