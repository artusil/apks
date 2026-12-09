#version 450
layout(set = 0, binding = 0) uniform sampler2D colorImage;
layout(set = 0, binding = 1) uniform sampler2D depthImage;
layout(push_constant) uniform CompositeParameters {
    float depthScale;
    float depthBias;
    float alphaCutoff;
} params;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 outputColor;
void main() {
    vec4 color = texture(colorImage, uv);
    if (color.a <= params.alphaCutoff) discard;
    float depth = texture(depthImage, uv).r * params.depthScale + params.depthBias;
    gl_FragDepth = clamp(depth, 0.0, 1.0);
    outputColor = color;
}
