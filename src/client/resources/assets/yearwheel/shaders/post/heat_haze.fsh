#version 330
#extension GL_ARB_separate_shader_objects : require

#include <minecraft:globals.glsl>

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// GameTime is the fraction of a day; whole numbers of waves per day do not jump when it wraps.
const float TURN = 6.2831853;

void main() {
    // Most of all over the hot ground, hardly at all in the sky.
    float strength = 0.0022 * (1.0 - smoothstep(0.35, 0.85, texCoord.y));
    float slow = sin(texCoord.y * 90.0 - GameTime * TURN * 1100.0 + sin(texCoord.x * 17.0) * 2.0);
    float fast = sin(texCoord.y * 170.0 + texCoord.x * 40.0 - GameTime * TURN * 1900.0);
    vec2 offset = vec2(slow + 0.5 * fast, 0.3 * fast) * strength;
    fragColor = vec4(texture(InSampler, clamp(texCoord + offset, 0.0, 1.0)).rgb, 1.0);
}
