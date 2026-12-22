// A disc under the bloom: the shaded mass of florets one cannot see through, and a soft halo around it.

layout(location = 0) in vec2 aCorner;  // -1..1

out vec2 vDisc;  // position in bloom radii

void main() {
    vDisc = aCorner * 2.0;
    gl_Position = toClip(toView(vec3(vDisc, -0.30)));
}
