#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform sampler2D uSampler;
uniform sampler2D uLut;
uniform float uBright;
uniform float uContrast;
uniform float uSat;
uniform float uWarm;
uniform float uLutAmt;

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
  // vTextureObjectCoord harus tetap dipakai, kalau tidak atributnya dibuang driver dan library error.
  if (vTextureObjectCoord.x < -1000.0) {
    gl_FragColor = base;
    return;
  }
  vec3 col = base.rgb + uBright;
  col = (col - 0.5) * uContrast + 0.5;
  float l = dot(col, vec3(0.299, 0.587, 0.114));
  col = mix(vec3(l), col, uSat);
  col.r += uWarm * 0.1;
  col.b -= uWarm * 0.1;
  col = clamp(col, 0.0, 1.0);
  if (uLutAmt > 0.0) col = mix(col, lookup(col), uLutAmt);
  gl_FragColor = vec4(col, base.a);
}
