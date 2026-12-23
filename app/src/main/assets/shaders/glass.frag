#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
uniform sampler2D uTex;      // blurred scene
uniform vec4 uScreen;        // panel rect in 0..1 screen space (y up)
uniform vec2 uHalf;          // half size / radius
uniform float uAlpha;
uniform float uPress;
uniform vec4 uTint;
uniform float uPx;           // one pixel / radius
void main() {
    vec2 p = (vUv - 0.5) * 2.0 * uHalf;
    vec2 q = abs(p) - uHalf + 1.0;
    float d = length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - 1.0;
    float mask = smoothstep(uPx, -uPx, d);
    // lens-like refraction close to the rim
    float rim = smoothstep(-0.55, 0.0, d);
    vec2 uv = vUv + (0.5 - vUv) * rim * rim * 0.10;
    vec3 c = texture2D(uTex, uScreen.xy + uv * uScreen.zw).rgb;
    float l = dot(c, vec3(0.30, 0.59, 0.11));
    c = mix(vec3(l), c, 1.25);
    c = mix(c, uTint.rgb, uTint.a);
    c += 0.07 * (1.0 - vUv.y) + 0.10 * uPress;
    float edge = smoothstep(-3.2 * uPx, -1.2 * uPx, d);
    c += edge * mix(0.10, 0.34, 1.0 - vUv.y);
    gl_FragColor = vec4(c, 1.0) * mask * uAlpha;
}
