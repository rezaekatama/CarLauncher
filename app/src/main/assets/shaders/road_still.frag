#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// Light mode: the parts of road.frag that stay put on screen, as one premultiplied layer over road_lite.frag.
varying vec2 vRoad;
varying vec3 vMisc;
varying float vScrX;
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
uniform float uLamp;

vec4 over(vec4 below, vec3 c, float a) {
    return vec4(c * a, a) + below * (1.0 - a);
}
float line(float t, float c, float w, float aa) {
    return smoothstep(w + aa, w - aa, abs(t - c));
}
void main() {
    float s = vRoad.x;
    float t = vRoad.y;
    float z = vMisc.z;
    vec4 o = vec4(0.0);
    o = over(o, vec3(0.0), 0.07 * smoothstep(0.55, 0.0, abs(abs(t - 0.75) - 0.72)));
    float aa = 0.006 + z * z * 0.0005;
    o = over(o, uTint * 0.98, 0.80 * clamp(line(t, -1.25, 0.07, aa) + line(t, 8.55, 0.07, aa), 0.0, 1.0));
    float sh = smoothstep(uUnder.x, uUnder.x + 0.70, s) * smoothstep(uUnder.y, uUnder.y - 0.80, s)
        * smoothstep(-0.38, 0.18, t) * smoothstep(uUnder.z, uUnder.z - 0.70, t);
    o = over(o, vec3(0.0), uShadow * (1.0 - 0.45 * uLamp) * sh);   // fainter where lamps light the road

    vec2 ruv = vec2(vScrX / z / 1827.0 - uPan, 0.93 - min(1.0 / z, 0.4) * 1.1);
    vec3 sky = mix(texture2D(uSkyA, ruv, 6.0).rgb, texture2D(uSkyB, ruv, 6.0).rgb, uMix);
    float graze = z / (z + 14.0);
    o = over(o, sky, (graze * 0.30 + uWet * (0.28 + 0.12 * graze)) * (1.0 - 0.75 * sh));

    float a = max(-(s + 0.75), 0.0);
    // wide and soft: a sharp edge makes the asphalt behind it look like a black patch
    float cone = smoothstep(3.0 + a * 0.75, 0.0, abs(t - 0.75)) * smoothstep(0.0, 0.7, a) * exp(-a * 0.20);
    o.rgb += uLamp * (uTint * 0.61 + 0.035) * cone * vec3(1.5, 1.42, 1.26) * (1.0 - 0.35 * sh);

    o = over(o, uHaze, clamp(1.0 - exp(-z * (0.007 + 0.07 * uFog)), 0.0, 1.0));
    gl_FragColor = o;
}
