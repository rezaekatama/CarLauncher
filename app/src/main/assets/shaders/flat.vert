// Quad in design space (1672x941 px, origin top-left).
attribute vec2 aPos;
uniform vec4 uRect;   // x, y, w, h
uniform vec4 uView;   // design px -> NDC: scale.xy, offset.zw
varying vec2 vUv;
varying vec2 vPx;
void main() {
    vUv = aPos;
    vPx = uRect.xy + aPos * uRect.zw;
    gl_Position = vec4(vPx * uView.xy + uView.zw, 0.0, 1.0);
}
