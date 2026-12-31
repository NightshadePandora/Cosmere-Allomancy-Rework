#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float Gain;
uniform float Glare;
uniform float Floor;

in vec2 texCoord;
out vec4 fragColor;

const vec3 LUMA = vec3(0.299, 0.587, 0.114);

void main() {
    vec3 color = texture(DiffuseSampler, texCoord).rgb;
    vec3 lit = color;

    float luma = dot(lit, LUMA);
    float t = clamp((luma - Floor) / max(1.0 - Floor, 1e-4), 0.0, 1.0);

    // Only bright areas should react. Darks stay unchanged.
    float bright = smoothstep(0.20, 0.95, t);
    float hi = smoothstep(0.45, 1.0, t);

    if (Glare > 0.001) {
        vec2 step = (1.0 + 10.0 * Glare) / InSize;
        vec2 diag = step * 0.7071;
        vec3 bleed = texture(DiffuseSampler, texCoord + vec2(step.x, 0.0)).rgb
                + texture(DiffuseSampler, texCoord - vec2(step.x, 0.0)).rgb
                + texture(DiffuseSampler, texCoord + vec2(0.0, step.y)).rgb
                + texture(DiffuseSampler, texCoord - vec2(0.0, step.y)).rgb
                + texture(DiffuseSampler, texCoord + diag).rgb
                + texture(DiffuseSampler, texCoord - diag).rgb
                + texture(DiffuseSampler, texCoord + vec2(diag.x, -diag.y)).rgb
                + texture(DiffuseSampler, texCoord + vec2(-diag.x, diag.y)).rgb;
        float bloomAmt = (0.15 + 0.85 * hi) * Glare;
        lit = mix(lit, max(lit, bleed * 0.125), clamp(bloomAmt, 0.0, 1.0));
    }

    if (luma > Floor) {
        float lift = Gain * bright * (0.2 + 3.0 * hi);
        lit += lit * lift;
        // strong bloom on bright highlights
        lit += vec3(Gain * hi * (0.25 + 1.25 * Glare));
    }

    // overexposure glare on brightest areas
    float glareWash = Glare * hi;
    lit = mix(lit, vec3(1.0), clamp(glareWash * 0.55, 0.0, 1.0));

    fragColor = vec4(max(lit, 0.0), 1.0);
}
