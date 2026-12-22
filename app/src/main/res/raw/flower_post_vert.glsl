// A full-screen quad for the glow passes.

layout(location = 0) in vec2 aCorner;  // -1..1

out vec2 vUv;

void main() {
    vUv = aCorner * 0.5 + 0.5;
    gl_Position = vec4(aCorner, 0.0, 1.0);
}
