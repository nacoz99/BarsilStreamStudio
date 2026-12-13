#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform samplerExternalOES uObject;
uniform sampler2D uSampler;
uniform sampler2D uLut;
uniform float uAlpha;
uniform vec2 uCrop;
uniform vec2 uOff;
uniform vec2 uSize;
uniform vec2 uRotCS;
uniform vec2 uFlip;
uniform float uBright;
uniform float uContrast;
uniform float uSat;
uniform float uWarm;
uniform float uLutAmt;
uniform float uKey;

varying vec2 vTextureCoord;
varying vec2 vTextureObjectCoord;

vec3 lookup(vec3 c) {
  float b = c.b * 63.0;
  float b0 = floor(b);
  float b1 = min(b0 + 1.0, 63.0);
  vec2 q0 = vec2(mod(b0, 8.0), floor(b0 / 8.0));
  vec2 q1 = vec2(mod(b1, 8.0), floor(b1 / 8.0));
  vec2 g = vec2(0.5 / 512.0) + (0.125 - 1.0 / 512.0) * c.rg;
  vec3 a = texture2D(uLut, q0 * 0.125 + g).rgb;
  vec3 d = texture2D(uLut, q1 * 0.125 + g).rgb;
  return mix(a, d, b - b0);
}

void main() {
  vec4 base = texture2D(uSampler, vTextureCoord);
  vec2 o = vTextureObjectCoord;
  if (o.x < 0.0 || o.x > 1.0 || o.y < 0.0 || o.y > 1.0) {
    gl_FragColor = base;
    return;
  }
  vec2 p = (o - 0.5) * uCrop;
  p = vec2(uRotCS.x * p.x + uRotCS.y * p.y, -uRotCS.y * p.x + uRotCS.x * p.y);
  p *= uFlip;
  vec3 col = texture2D(uObject, uOff + (p + 0.5) * uSize).rgb;
  if (uKey > 0.5 && max(col.r, max(col.g, col.b)) < 0.02) {
    gl_FragColor = base;
    return;
  }
  col += uBright;
  col = (col - 0.5) * uContrast + 0.5;
  float l = dot(col, vec3(0.299, 0.587, 0.114));
  col = mix(vec3(l), col, uSat);
  col.r += uWarm * 0.1;
  col.b -= uWarm * 0.1;
  col = clamp(col, 0.0, 1.0);
  if (uLutAmt > 0.0) col = mix(col, lookup(col), uLutAmt);
  gl_FragColor = vec4(mix(base.rgb, col, uAlpha), 1.0);
}
