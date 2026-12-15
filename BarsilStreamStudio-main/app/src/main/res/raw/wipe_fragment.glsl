precision mediump float;

uniform sampler2D uSampler;   // gambar sekarang (scene baru)
uniform sampler2D uOld;       // potret scene lama
uniform float uProgress;      // 0 = semua lama, 1 = semua baru
uniform float uShape;         // 0 kiri, 1 kanan, 2 bawah, 3 diagonal, 4 lingkaran, 5 jam, 6 tirai
uniform float uAspect;        // lebar / tinggi keluaran
uniform float uFlipX;
uniform float uFlipY;

varying vec2 vTextureCoord;
varying vec2 vTextureObjectCoord;

void main() {
  vec2 uv = vTextureObjectCoord;
  vec2 s = vec2(mix(uv.x, 1.0 - uv.x, uFlipX), mix(uv.y, 1.0 - uv.y, uFlipY));
  float c;
  if (uShape < 0.5) c = 1.0 - s.x;
  else if (uShape < 1.5) c = s.x;
  else if (uShape < 2.5) c = s.y;
  else if (uShape < 3.5) c = (s.x + s.y) * 0.5;
  else if (uShape < 4.5) {
    vec2 d = (s - 0.5) * vec2(uAspect, 1.0);
    c = length(d) / length(vec2(uAspect, 1.0) * 0.5);
  } else if (uShape < 5.5) {
    vec2 d = (s - 0.5) * vec2(uAspect, 1.0);
    c = fract(atan(d.x, -d.y) / 6.2831853 + 1.0);
  } else c = fract(s.x * 8.0);
  float soft = 0.015;
  float edge = uProgress * (1.0 + 2.0 * soft) - soft;
  float isNew = 1.0 - smoothstep(edge - soft, edge + soft, c);
  gl_FragColor = mix(texture2D(uOld, uv), texture2D(uSampler, vTextureCoord), isNew);
}
