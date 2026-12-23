#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
varying vec2 vUv;
uniform sampler2D uTex;
uniform vec2 uDir;
void main() {
    vec2 uv = vec2(vUv.x, 1.0 - vUv.y);
    vec3 c = texture2D(uTex, uv).rgb * 0.227
        + (texture2D(uTex, uv + uDir * 1.385).rgb + texture2D(uTex, uv - uDir * 1.385).rgb) * 0.316
        + (texture2D(uTex, uv + uDir * 3.231).rgb + texture2D(uTex, uv - uDir * 3.231).rgb) * 0.0705;
    gl_FragColor = vec4(c, 1.0);
}
