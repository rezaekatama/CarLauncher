#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vDisc;
uniform sampler2D uTex;  // 4 cells: 0, 10, 24, 45 degrees of rotational blur
uniform float uCellA;
uniform float uCellB;
uniform float uMix;
uniform vec3 uTint;
void main() {
    vec2 d = vDisc;
    vec4 a = texture2D(uTex, vec2((d.x + uCellA) * 0.25, d.y));
    vec4 b = texture2D(uTex, vec2((d.x + uCellB) * 0.25, d.y));
    float r = length(d - 0.5) * 2.16;
    float alpha = smoothstep(1.0, 0.97, r);
    gl_FragColor = vec4(mix(a.rgb, b.rgb, uMix) * uTint, 1.0) * alpha;
}
