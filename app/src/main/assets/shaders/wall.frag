#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// uKind 0 = kerb (black/white blocks), 1 = pavement, 2 = zebra crossing, 3 = lamp post, 4 = guard rail
varying vec2 vRoad;
varying vec2 vTexR;
varying vec3 vMisc;
uniform sampler2D uTex;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uKind;
uniform float uDist2;    // where the crossing is
uniform float uFog;
uniform float uLamp;
uniform float uStep;
uniform float uShadow;   // of the car, on the crossing; 0 in light mode, where a later layer has both
uniform vec3 uUnder;   // as in road.frag
uniform float uHead;     // headlights, likewise
void main() {
    float s = vMisc.x;
    float h = vMisc.y;
    float z = vMisc.z;
    float soft = 0.03 + uStep * 0.5 + z * 0.012;
    float grain = texture2D(uTex, vTexR * vec2(0.12, 0.5)).b;
    float v;
    float cover = 1.0;
    float strip = 0.0;
    if (uKind < 0.5) {
        float d = abs(mod(s, 2.0) - 1.0);
        v = mix(0.14, 0.80, smoothstep(0.5 - soft, 0.5 + soft, d)) + (grain - 0.5) * 0.25;
    } else if (uKind < 1.5) {
        // slabs of 60 cm, a darker band along the kerb and the yellow strip for the blind
        float across = vRoad.y - 9.0;
        v = 0.47 + (grain - 0.5) * 0.22 - 0.10 * smoothstep(0.52, 0.48, abs(across - 0.5));
        float d = abs(mod(s, 1.2) - 0.6);
        v -= 0.16 * smoothstep(0.02 + soft, 0.0, d) * 0.02 / (0.02 + soft * 0.4);
        strip = smoothstep(0.02 + z * 0.002, 0.0, abs(across - 1.45) - 0.17);
    } else if (uKind < 2.5) {
        // bars of half a metre, and the line to stop at
        float s0 = vRoad.x - uDist2;
        float aa = 0.01 + z * z * 0.0004;
        float edge = 0.04 + uStep * 0.5 + z * 0.006;
        float bars = smoothstep(0.25 + aa, 0.25 - aa, abs(mod(vRoad.y, 1.0) - 0.5)) * smoothstep(1.6 + edge, 1.6 - edge, abs(s0));
        float halt = smoothstep(0.17 + edge, 0.17 - edge, abs(s0 - 3.2)) * 0.34 / (0.34 + uStep);
        float side = smoothstep(-1.15, -1.05, vRoad.y) * smoothstep(8.45, 8.35, vRoad.y);
        cover = max(bars, halt) * side * (0.72 + 0.5 * (grain - 0.5));
        float sh = smoothstep(uUnder.x - 0.20, uUnder.x + 0.60, vRoad.x) * smoothstep(uUnder.y, uUnder.y - 0.80, vRoad.x)
            * smoothstep(-0.38, 0.18, vRoad.y) * smoothstep(uUnder.z + 0.15, uUnder.z - 0.60, vRoad.y);
        v = 0.94 * (1.0 - uShadow * sh);
        float a = max(-(vRoad.x + 0.75), 0.0);
        v += uHead * 1.2 * smoothstep(1.3 + a * 0.45, 0.2, abs(vRoad.y - 0.75)) * smoothstep(0.0, 0.7, a) * exp(-a * 0.20);
    } else if (uKind < 3.5) {
        float d = (mod(s, 24.0) - 12.0) / 0.16;   // round, and lit from the left
        v = 0.20 + 0.34 * clamp(1.0 - abs(d - 0.34) * 1.9, 0.0, 1.0);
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
    vec3 c = uTint * mix(vec3(v), vec3(0.74, 0.56, 0.16), strip);
    float q = mod(s, 24.0) - 12.0;
    c += uLamp * v * (0.15 + exp(-q * q * 0.03)) * vec3(1.0, 0.66, 0.34) * 0.6;
    float hz = clamp(1.0 - exp(-z * (0.012 + 0.07 * uFog)), 0.0, 1.0);
    gl_FragColor = vec4(mix(c, uHaze, hz), 1.0) * cover;
}
