#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vTexR;
varying vec3 vMisc;
varying float vScrX;
uniform sampler2D uTex;
uniform sampler2D uSkyA;
uniform sampler2D uSkyB;
uniform sampler2D uLand;   // what stands on the other shore
uniform vec4 uMirror;      // 1 / tile width, offset, 1 / height, strength
uniform float uMix;
uniform float uPan;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uFog;
uniform float uClear;
void main() {
    // on the edge of a triangle, antialiasing can look past the horizon
    float z = vMisc.z > 0.0 ? min(vMisc.z, 2000.0) : 2000.0;
    float drop = 1473.0 * (1.006 - vMisc.y) / z;   // design px below the horizon
    // ripples close by, long swells further out; both calm down before they turn into stripes
    float wave = (texture2D(uTex, vTexR * vec2(0.25, 0.5)).r - 0.5) / (1.0 + z * 0.05)
        + (texture2D(uTex, vTexR * vec2(1.0, 0.7) / 24.0).b - 0.5) * 0.6 / (1.0 + z * 0.03);
    float px = vScrX / vMisc.z;
    vec2 sv = vec2(px / 1827.0 - uPan, 0.95 - clamp(drop / 460.0 + wave * 0.06, 0.0, 0.5));
    vec3 c = texture2D(uSkyA, sv, 2.0).rgb;
    if (uMix > 0.0) c = mix(c, texture2D(uSkyB, sv, 2.0).rgb, uMix);
    c = mix(c, uHaze, 0.25);
    vec4 land = texture2D(uLand, vec2(px * uMirror.x + uMirror.y, 1.0 - min(drop * (1.0 + wave * 0.5) * uMirror.z, 1.0)), 1.5);
    c = c * (1.0 - land.a * uMirror.w) + mix(uHaze * land.a, uTint * land.rgb, uClear) * uMirror.w;
    c = mix(uTint * vec3(0.05, 0.20, 0.26), c, 0.42 + 0.36 * smoothstep(6.0, 90.0, z));
    c *= 1.0 + wave * 1.5;
    gl_FragColor = vec4(mix(c, uHaze, clamp(1.0 - exp(-z * (0.003 + 0.05 * uFog)), 0.0, 0.55 + 0.45 * uFog)), 1.0);
}
