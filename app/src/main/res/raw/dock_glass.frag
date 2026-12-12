#version 300 es
precision highp float;
in vec2 v_uv;
out vec4 outColor;

uniform sampler2D u_tex;
uniform vec2 u_res;
uniform vec2 u_center;
uniform vec2 u_halfSize;
uniform float u_vel;
uniform float u_scale;
uniform float u_dark;

const vec3 sky = vec3(0.220, 0.741, 0.973);

float sdRoundedBox(vec2 p, vec2 b, float r) {
    vec2 q = abs(p) - b + vec2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

vec2 gradCapsule(vec2 p, float halfLen) {
    p.x -= clamp(p.x, -halfLen, halfLen);
    float len = length(p);
    return len > 1e-4 ? p / len : vec2(0.0, 1.0);
}

vec3 sampleScene(vec2 uv) {
    // GLUtils uploads a top-down Android bitmap. Optical calculations remain in GL coordinates.
    vec3 base = texture(u_tex, vec2(uv.x, 1.0 - uv.y)).rgb;
    vec2 d = (uv * u_res - u_center) / (u_halfSize * vec2(1.6, 2.0));
    float glow = exp(-dot(d, d) * 1.45);
    float lum = dot(base, vec3(0.299, 0.587, 0.114));
    float mask = smoothstep(0.15, 0.85, mix(lum, 1.0 - lum, u_dark));
    return mix(base, sky, mask * glow * mix(0.15, 0.13, u_dark));
}

void main() {
    vec2 px = v_uv * u_res;
    vec2 p = px - u_center;
    float r = min(u_halfSize.x, u_halfSize.y);
    float halfLen = max(0.0, u_halfSize.x - r);
    float d = sdRoundedBox(p, u_halfSize, r);

    float speed = clamp(abs(u_vel), 0.0, 1.0);
    vec2 shift = vec2(2.5, -10.0 - speed * 4.5) * u_scale;
    float shadow = sdRoundedBox(p - shift, u_halfSize * vec2(0.97, 0.95), r * 0.95);
    float soft = 1.0 - smoothstep(-5.0 * u_scale, (26.0 + speed * 10.0) * u_scale, shadow);
    float contact = 1.0 - smoothstep(-2.0 * u_scale, 9.0 * u_scale, shadow + 3.0 * u_scale);
    vec3 bg = sampleScene(v_uv);
    vec3 under = mix(bg, bg * vec3(0.75, 0.82, 0.92), soft * 0.34 + contact * 0.14);
    // Only a dock-sized surface is rendered. Feather the ambient light into the app canvas.
    vec2 edge = min(px, u_res - px);
    vec3 surface = mix(vec3(1.0), vec3(16.0, 16.0, 17.0) / 255.0, u_dark);
    under = mix(surface, under, smoothstep(0.0, 15.0 * u_scale, min(edge.x, edge.y)));

    float aa = 1.15 * u_scale;
    float inside = 1.0 - smoothstep(-aa, aa, d);
    if (inside <= 0.001) {
        outColor = vec4(under, 1.0);
        return;
    }

    vec2 grad = gradCapsule(p, halfLen);
    float edgeT = clamp(1.0 + d / (r * 0.74), 0.0, 1.0);
    // The smaller lens leaves less space around the glyph. Keep the resting rim clear of its strokes.
    float depth = mix(14.0, 25.5, smoothstep(0.02, 0.60, speed));
    vec2 rim = -grad * pow(edgeT, 2.05) * (depth * u_scale);
    vec2 displacement = (rim - p * 0.115) / u_res;
    vec3 middle = sampleScene(clamp(v_uv + displacement, 0.001, 0.999));
    vec3 glass = vec3(
        sampleScene(clamp(v_uv + displacement * 1.12, 0.001, 0.999)).r,
        middle.g,
        sampleScene(clamp(v_uv + displacement * 0.88, 0.001, 0.999)).b
    );
    // A white glyph refracted onto charcoal would otherwise leave a bright red fringe at rest.
    glass = mix(glass, middle, u_dark * 0.82);

    float lower = pow(edgeT, 2.4) * max(0.0, -grad.y);
    glass += sky * lower * 0.11;
    vec2 normP = p / max(u_halfSize, vec2(1.0));
    // Use increasing smoothstep edges for defined behavior on mobile GPUs.
    float sheen = (1.0 - smoothstep(-0.55, 0.82, normP.x * 0.45 - normP.y * 0.95)) * (1.0 - edgeT * 0.42);
    glass = mix(glass, vec3(1.0), sheen * mix(0.17, 0.09, u_dark));

    float band = pow(edgeT, 3.3);
    vec2 dir = normalize(vec2(-0.62, 0.78));
    float specA = pow(max(0.0, dot(grad, dir)), 1.5) * band;
    float specB = pow(max(0.0, dot(grad, -dir)), 1.9) * band;
    glass = mix(glass, vec3(0.99, 0.995, 1.0), specA * mix(0.95, 0.53, u_dark));
    glass += sky * specB * 0.46;
    float bias = clamp(dot(grad, dir) * 0.5 + 0.5, 0.0, 1.0);
    vec3 contour = mix(vec3(0.56, 0.65, 0.78), vec3(1.0), bias);
    glass = mix(glass, contour, smoothstep(0.91, 0.99, edgeT) * mix(0.56, 0.26, u_dark));
    outColor = vec4(mix(under, clamp(glass, 0.0, 1.0), inside), 1.0);
}
