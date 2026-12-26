#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// Buildings: evenly lit pictures, coloured by the time of day, and their own lights when it gets dark.
varying vec2 vUv;
uniform sampler2D uTex;    // premultiplied
uniform sampler2D uGlow;   // the lights, on black
uniform float uPan;
uniform float uSpan;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uClear;      // 1 = crisp, 0 = lost in haze
uniform float uLights;
void main() {
    vec2 uv = vec2(vUv.x * uSpan - uPan, vUv.y);
    vec4 t = texture2D(uTex, uv);
    vec3 c = mix(uHaze * t.a, uTint * t.rgb, uClear * (1.0 - 0.30 * vUv.y));
    if (uLights > 0.0) {
        // the smaller copies of the picture serve as the glow around the lights
        vec3 near = texture2D(uGlow, uv, 2.5).rgb;
        vec3 wide = texture2D(uGlow, uv, 4.5).rgb;
        c += (texture2D(uGlow, uv).rgb + 0.45 * near + 0.35 * wide) * uLights;
    }
    gl_FragColor = vec4(c, t.a);
}
