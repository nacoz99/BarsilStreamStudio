#extension GL_OES_EGL_image_external : require
#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform samplerExternalOES uObject;
uniform sampler2D uSampler;
uniform float uAlpha;
uniform mat4 uTexM;
uniform vec2 uFit;
uniform vec2 uOff;
uniform vec2 uSize;
uniform vec3 uKey;
uniform float uKeyOn;
uniform float uSim;
uniform float uSmooth;
uniform float uSpill;

varying vec2 vTextureCoord;
varying vec2 vTextureObjectCoord;

vec2 chromaOf(vec3 c) {
  float y = dot(c, vec3(0.299, 0.587, 0.114));
  return vec2((c.b - y) * 0.565, (c.r - y) * 0.713);
}

void main() {
  vec4 base = texture2D(uSampler, vTextureCoord);
  vec2 o = vTextureObjectCoord;
  if (o.x < 0.0 || o.x > 1.0 || o.y < 0.0 || o.y > 1.0) {
    gl_FragColor = base;
    return;
  }
  vec2 p = (uOff + o * uSize - 0.5) / uFit + 0.5;
  if (p.x < 0.0 || p.x > 1.0 || p.y < 0.0 || p.y > 1.0) {
    gl_FragColor = base;
    return;
  }
  vec3 col = texture2D(uObject, (uTexM * vec4(p.x, 1.0 - p.y, 0.0, 1.0)).xy).rgb;
  float a = 1.0;
  if (uKeyOn > 0.5) {
    float d = distance(chromaOf(col), chromaOf(uKey));
    a = smoothstep(uSim, uSim + uSmooth + 0.001, d);
    float l = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(vec3(l), col, smoothstep(uSim, uSim + uSpill + 0.001, d));
  }
  gl_FragColor = vec4(mix(base.rgb, col, a * uAlpha), 1.0);
}
