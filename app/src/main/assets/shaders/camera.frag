#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif
// What the cameras see around the car, drawn by 360 Viewer. Its colours are already multiplied with their alpha.
varying vec2 vUv;
uniform samplerExternalOES uTex;
uniform mat4 uCrop;
uniform float uAlpha;
void main() {
    gl_FragColor = texture2D(uTex, (uCrop * vec4(vUv.x, 1.0 - vUv.y, 0.0, 1.0)).xy) * uAlpha;
}
