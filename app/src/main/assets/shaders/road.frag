#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vRoad;
varying vec2 vTexR;
varying vec3 vMisc;
varying float vScrX;
uniform sampler2D uTex;
uniform sampler2D uSkyA;
uniform sampler2D uSkyB;
uniform float uMix;
uniform float uPan;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uFog;
uniform float uWet;
uniform float uShadow;
uniform vec3 uUnder;   // where the shadow of the car begins and ends, and how wide it is
uniform float uLamp;     // headlights
uniform float uPool;     // street lights, 0 = none
uniform float uSmear;    // 0 standing still .. 1 fully motion-blurred
uniform float uStep;     // metres per frame
uniform float uFlash;

float line(float t, float c, float w, float aa) {
    return smoothstep(w + aa, w - aa, abs(t - c));
}
void main() {
    float s = vRoad.x;
    float t = vRoad.y;
    float z = vMisc.z;
    vec3 detail = texture2D(uTex, vTexR * 0.5).rgb;
    float grain = mix(detail.r, detail.g, uSmear);
    float stain = texture2D(uTex, vec2(vTexR.x / 24.0, vTexR.y / 12.0)).b;
    vec3 c = uTint * (0.17 + 0.62 * (grain - 0.5) / (1.0 + z * 0.075) + 0.05 * (stain - 0.5));
    // polished wheel tracks
    c *= 1.0 - 0.07 * smoothstep(0.55, 0.0, abs(abs(t - 0.75) - 0.72));

    // paint: near edge line, two dashed dividers, far edge line
    float aa = 0.006 + z * z * 0.0005;
    float dashAa = 0.05 + uStep * 0.5 + z * 0.006;
    float d = abs(mod(vMisc.x, 12.0) - 6.0);
    float dash = smoothstep(2.0 + dashAa, 2.0 - dashAa, d);
    float paint = line(t, -1.25, 0.07, aa) + line(t, 8.55, 0.07, aa)
        + dash * (line(t, 2.75, 0.07, aa) + line(t, 5.75, 0.07, aa));
    c = mix(c, uTint * 0.98, clamp(paint, 0.0, 1.0) * (0.80 + 0.5 * (grain - 0.5)));

    // contact shadow
    float sh = smoothstep(uUnder.x, uUnder.x + 0.70, s) * smoothstep(uUnder.y, uUnder.y - 0.80, s)
        * smoothstep(-0.38, 0.18, t) * smoothstep(uUnder.z, uUnder.z - 0.70, t);
    c *= 1.0 - uShadow * (1.0 - 0.45 * uLamp) * sh;   // fainter where lamps light the road

    // sky mirrored in the asphalt, strong when wet
    vec2 ruv = vec2(vScrX / z / 1827.0 - uPan, 0.93 - min(1.0 / z, 0.4) * 1.1);
    vec3 sky = texture2D(uSkyA, ruv, 6.0).rgb;
    if (uMix > 0.0) sky = mix(sky, texture2D(uSkyB, ruv, 6.0).rgb, uMix);   // only while the sky changes
    float graze = z / (z + 14.0);
    float puddle = smoothstep(0.42, 0.66, stain);
    c = mix(c, sky, (graze * 0.30 + uWet * (0.16 + 0.20 * puddle + 0.12 * graze)) * (1.0 - 0.75 * sh));

    // headlight pool ahead of the bumper, warm pools under passing street lights
    float a = max(-(s + 0.75), 0.0);
    // wide and soft: a sharp edge makes the asphalt behind it look like a black patch
    float cone = smoothstep(3.0 + a * 0.75, 0.0, abs(t - 0.75)) * smoothstep(0.0, 0.7, a) * exp(-a * 0.20);
    float q = mod(vMisc.x, 24.0) - 12.0;
    float pool = uPool * (0.30 + 0.70 * exp(-(q * q) * 0.030 - (t - 7.0) * (t - 7.0) * 0.045));   // never dark in between
    c += (c * 1.2 + uTint * 0.40 + 0.035) * (uLamp * cone * vec3(1.0, 0.95, 0.84) * 1.5 + pool * vec3(1.0, 0.66, 0.34) * 1.1) * (1.0 - 0.35 * sh);

    c += uFlash * 0.12;
    float hz = clamp(1.0 - exp(-z * (0.007 + 0.07 * uFog)), 0.0, 1.0);
    gl_FragColor = vec4(mix(c, uHaze, hz), 1.0);
}
