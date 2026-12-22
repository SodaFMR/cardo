// One direction of the glow's blur. The first pass also keeps mostly the bright parts of the bloom.

in vec2 vUv;

uniform sampler2D uSource;
uniform vec4 uBlur;  // step x, step y, mip level, 1 = keep the bright parts only

out vec4 fragColor;

vec4 tap(vec2 uv) {
    vec4 c = textureLod(uSource, uv, uBlur.z);
    float luma = dot(c.rgb, vec3(0.299, 0.587, 0.114));
    return c * mix(1.0, 0.30 + 0.70 * smoothstep(0.25, 0.85, luma), uBlur.w);
}

void main() {
    vec2 d = uBlur.xy;
    vec4 c = tap(vUv) * 0.227;
    c += (tap(vUv + d) + tap(vUv - d)) * 0.194;
    c += (tap(vUv + d * 2.0) + tap(vUv - d * 2.0)) * 0.121;
    c += (tap(vUv + d * 3.0) + tap(vUv - d * 3.0)) * 0.054;
    c += (tap(vUv + d * 4.0) + tap(vUv - d * 4.0)) * 0.016;
    fragColor = c;
}
