#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// One hedge of tea on the bank beside the road, standing upright; the app draws them from the last to the first.
varying vec2 vTexR;       // repeats every 24 m along the road
varying vec3 vMisc;
uniform sampler2D uTex;   // premultiplied, 24 x 1.5 m
uniform vec4 uRow;        // where the picture starts, height of the foot, brightness, direction
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uFog;
uniform float uSmear;
void main() {
    float z = max(vMisc.z, 1.0);
    vec4 t = texture2D(uTex, vec2(vTexR.x * uRow.w / 24.0 + uRow.x, 1.0 - (vMisc.y - uRow.y) / 1.5), uSmear * 0.8);
    float far = clamp(1.0 - exp(-z * (0.0045 + 0.06 * uFog)), 0.0, 0.45 + 0.55 * uFog);
    gl_FragColor = vec4(mix(t.rgb * uTint * uRow.z, uHaze * t.a, far), t.a);
}
