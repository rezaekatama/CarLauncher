#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
uniform sampler2D uTex;
uniform vec3 uTint;
uniform vec3 uLift;      // ambient bounce
uniform float uSat;
uniform float uFlash;
void main() {
    vec4 t = texture2D(uTex, vUv);   // premultiplied
    float l = dot(t.rgb, vec3(0.30, 0.59, 0.11));
    vec3 c = mix(vec3(l), t.rgb, uSat) * uTint;
    c += t.rgb * uLift * (1.0 - vUv.y);
    c += t.rgb * uFlash * 0.8;
    gl_FragColor = vec4(min(c, vec3(t.a)), t.a);
}
