// Unit disc -> wheel ellipse; the texture is rotated, the ellipse is not.
attribute vec2 aPos;
uniform vec2 uCentre;
uniform vec4 uMat;    // ellipse matrix, column major
uniform vec2 uRot;    // cos, sin of wheel angle
uniform vec4 uView;
varying vec2 vDisc;
void main() {
    vec2 q = (aPos * 2.0 - 1.0) * 1.08;
    vec2 p = uCentre + uMat.xy * q.x + uMat.zw * q.y;
    vDisc = vec2(uRot.x * q.x - uRot.y * q.y, uRot.y * q.x + uRot.x * q.y) / 1.08 * 0.5 + 0.5;
    gl_Position = vec4(p * uView.xy + uView.zw, 0.0, 1.0);
}
