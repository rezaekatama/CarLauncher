#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// What the cameras see around the car, drawn by 360 Viewer. Its colours are already multiplied with their alpha.
varying vec2 vUv;
varying vec2 vPx;
uniform samplerExternalOES uTex;
uniform mat4 uCrop;
uniform float uAlpha;
uniform float uStudio;   // 1 while parking: what is further away loses its colour
uniform vec4 uInset;     // centre and half size of the rear camera's picture in it, which gets round corners
const float ROUND = 40.0;
void main() {
    vec4 c = texture2D(uTex, (uCrop * vec4(vUv.x, 1.0 - vUv.y, 0.0, 1.0)).xy);
    if (uStudio > 0.5) {
        float l = dot(c.rgb, vec3(0.30, 0.59, 0.11));
        vec2 q = abs(vPx - uInset.xy) - uInset.zw;
        if (max(q.x, q.y) < 3.0) c *= smoothstep(1.0, -1.0, length(max(q + ROUND, 0.0)) - ROUND);
        else c.rgb = mix(l * vec3(0.47, 0.49, 0.53), c.rgb, smoothstep(0.25, 0.85, c.a));
    }
    gl_FragColor = c * uAlpha;
}
