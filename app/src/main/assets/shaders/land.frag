#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// Mountains, forest and shore: evenly lit photos, coloured by the time of day.
varying vec2 vUv;
uniform sampler2D uTex;   // premultiplied
uniform float uPan;
uniform float uSpan;
uniform vec3 uHaze;
uniform vec3 uTint;
uniform float uClear;     // 1 = crisp, 0 = lost in haze
uniform float uMist;      // extra haze at the foot
void main() {
    vec4 t = texture2D(uTex, vec2(vUv.x * uSpan - uPan, vUv.y));
    gl_FragColor = vec4(mix(uHaze * t.a, uTint * t.rgb, uClear * (1.0 - uMist * vUv.y)), t.a);
}
