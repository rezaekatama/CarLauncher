#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// One row of rice beside the road, standing upright; drawn from the last to the first.
varying vec2 vTexR;       // repeats every 96 m along the road
varying vec3 vMisc;
uniform sampler2D uTex;   // premultiplied, 24 m x 1.125 m of green rice and as much of ripe rice
uniform vec3 uRow;        // where the plots start in metres, height of the foot, brightness
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uFog;
uniform float uSmear;
void main() {
    float z = max(vMisc.z, 1.0);
    // plots of 32 m; some are ripe, and the young ones are lighter
    float x = (vTexR.x + uRow.x + 0.22 * sin(vMisc.y * 19.0 + uRow.x) + 0.13 * sin(vMisc.y * 47.0) + 0.5 * vMisc.y) / 32.0;   // leaves hang over the edge
    float plot = mod(floor(x), 3.0);
    float kind = fract(sin(plot * 2.4 + floor(uRow.x)) * 43.7);
    float ripe = step(0.62, kind);
    float young = step(kind, 0.25);
    float up = clamp((vMisc.y - uRow.y) / 1.125, 0.012, 0.988);
    // both are read everywhere: a jump in the coordinates would pick the wrong mip level along the edge
    vec2 uv = vec2((vTexR.x + uRow.x) / 24.0, 0.5 - 0.5 * up);
    vec4 t = mix(texture2D(uTex, uv, uSmear * 0.8), texture2D(uTex, uv + vec2(0.0, 0.5), uSmear * 0.8), ripe);
    t *= 1.0 - smoothstep(0.90, 0.98, up);   // far away the ripe rice below shows through at the top
    vec3 c = t.rgb * uTint * uRow.z * mix(vec3(1.0), vec3(1.40, 1.18, 1.15), young);
    float far = clamp(1.0 - exp(-z * (0.0045 + 0.06 * uFog)), 0.0, 0.45 + 0.55 * uFog);
    gl_FragColor = vec4(mix(c, uHaze * t.a, far), t.a);
}
