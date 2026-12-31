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

    // Bright areas get the effect; dark areas stay mostly unchanged.
    float bright = pow(t, 1.2);
    float hi = smoothstep(0.35, 1.0, t);

    if (Glare > 0.001) {
        vec2 step = (1.0 + 8.0 * Glare) / InSize;
        vec2 diag = step * 0.7071;
        vec3 bleed = texture(DiffuseSampler, texCoord + vec2(step.x, 0.0)).rgb
                + texture(DiffuseSampler, texCoord - vec2(step.x, 0.0)).rgb
                + texture(DiffuseSampler, texCoord + vec2(0.0, step.y)).rgb
                + texture(DiffuseSampler, texCoord - vec2(0.0, step.y)).rgb
                + texture(DiffuseSampler, texCoord + diag).rgb
                + texture(DiffuseSampler, texCoord - diag).rgb
                + texture(DiffuseSampler, texCoord + vec2(diag.x, -diag.y)).rgb
                + texture(DiffuseSampler, texCoord + vec2(-diag.x, diag.y)).rgb;
        float bloomAmt = Glare * (0.15 + 0.85 * hi);
        lit = mix(lit, max(lit, bleed * 0.125), bloomAmt);
    }

    if (luma > Floor) {
        float lift = Gain * bright * (0.35 + 1.65 * hi);
        lit += lit * lift;
        // bright glare bloom/white push on already-bright pixels
        lit += vec3(Gain * hi * (0.10 + 0.45 * Glare));
        // slight contrast protection in dark mids
        float darkProtect = (1.0 - t);
        lit = mix(lit, color, darkProtect * 0.15);
    }

    // overload glare in bright scenes: wash detail a bit at very bright spots
    float glareWash = Glare * hi * 0.35;
    lit = mix(lit, vec3(max(lit.r, max(lit.g, lit.b))), glareWash * 0.15);
    lit = mix(lit, vec3(1.0), glareWash);

    fragColor = vec4(max(lit, 0.0), 1.0);
}
