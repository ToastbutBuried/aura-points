#version 150

uniform sampler2D Sampler0;
uniform vec2 Focus;
uniform vec3 Tint;
// x = 0 black and white, 1 the same turned round in the aura's colour; y = strength; z = width / height; w = seed
uniform vec4 Shape;

in vec2 uv;
flat in vec2 light;
out vec4 fragColor;

float lum(vec2 p) {
	return dot(texture(Sampler0, p).rgb, vec3(0.299, 0.587, 0.114));
}

float soft(vec2 p, vec2 o) {
	return lum(p) * 0.4 + 0.15 * (lum(p + vec2(o.x, 0.0)) + lum(p - vec2(o.x, 0.0)) + lum(p + vec2(0.0, o.y)) + lum(p - vec2(0.0, o.y)));
}

float hash(float n) {
	return fract(sin(n * 127.1 + Shape.w * 311.7) * 43758.5453);
}

// Thin wedges from the edge of the screen towards the hit, each with its own length and width.
float wedges(vec2 d, float r, float count, float share, float inner) {
	float a = (atan(d.y, d.x) / 6.2831853 + 0.5) * count;
	float id = floor(a);
	if (hash(id) > share) return 0.0;
	float from = inner + 0.35 * hash(id + 71.0);
	float wide = 0.5 * smoothstep(from, from + 0.75, r) * (0.35 + 0.65 * hash(id + 13.0));
	return 1.0 - smoothstep(wide - 0.05, wide, abs(fract(a) - 0.5));
}

void main() {
	// the picture jumps towards the hit, the second one further, each a little off to another side
	float jump = (Shape.x < 0.5 ? 0.025 : 0.055) * Shape.y;
	vec2 at = Focus + (uv - Focus) * (1.0 - jump) + (vec2(hash(3.0 + Shape.x), hash(5.0 + Shape.x)) - 0.5) * 0.4 * jump;
	vec2 px = 1.0 / vec2(textureSize(Sampler0, 0));
	// drawn as if the picture were 480 lines high: the same strokes on every screen
	vec2 dot1 = px * max(1.0, 1.0 / px.y / 480.0);
	// a little soft first, or grass and leaves turn into noise
	float l = soft(at, dot1 * 1.5);
	// light or dark is judged half against the whole picture, half against what is around, so a dark mob on dark ground still has a shape
	float near = 0.0;
	for (int i = 0; i < 12; i++) {
		float t = float(i) * 0.5236;
		near += lum(at + vec2(cos(t) / Shape.z, sin(t)) * (0.045 + 0.05 * float(i % 3)));
	}
	near /= 12.0;
	float cut = clamp(mix(light.x + light.y * 0.1, near, 0.45), 0.03, 0.85);
	// on dark ground only what clearly stands out turns light: grass must not speckle
	if (near < light.x) cut = max(cut, min(near + 0.05 + light.y * 0.3, 0.85));
	float edge = 0.015 + light.y * 0.05;
	float bw = smoothstep(cut - edge, cut + edge, l);
	// outlines: a stroke in the other colour wherever the picture steps
	float gx = soft(at + vec2(dot1.x * 1.6, 0.0), dot1) - soft(at - vec2(dot1.x * 1.6, 0.0), dot1);
	float gy = soft(at + vec2(0.0, dot1.y * 1.6), dot1) - soft(at - vec2(0.0, dot1.y * 1.6), dot1);
	float least = 0.065 + light.y * 0.26;
	float line = smoothstep(least, least + 0.05, length(vec2(gx, gy)));
	bw = mix(bw, bw < 0.5 ? 1.0 : 0.0, line * (bw < 0.5 ? 1.0 : 0.6));

	vec2 d = (uv - Focus) * vec2(Shape.z, 1.0);
	float r = length(d);
	// the hit itself: a ragged white star
	float a = atan(d.y, d.x);
	float spike = 0.035 + 0.05 * pow(abs(sin(a * 4.0 + Shape.w * 9.0)), 6.0) + 0.03 * pow(abs(sin(a * 7.0 + Shape.w * 5.0)), 10.0);
	float star = 1.0 - smoothstep(spike, spike + 0.006, r);
	float rays = max(wedges(d, r, 90.0, 0.34, 0.24), wedges(d, r, 38.0, 0.22, 0.34));

	vec3 ink;
	if (Shape.x < 0.5) {
		bw = mix(bw, 0.0, rays);
		bw = max(bw, star);
		ink = vec3(bw);
	} else {
		// turned round: what was dark burns in the aura's colour, what was light goes black
		float inv = max(1.0 - bw, rays);
		vec3 hot = mix(Tint, vec3(1.0), 0.18 + 0.6 * (1.0 - smoothstep(0.0, 0.45, r)));
		ink = mix(vec3(0.0), hot, inv);
		ink = mix(ink, vec3(0.0), star);
	}
	fragColor = vec4(mix(texture(Sampler0, at).rgb, ink, Shape.y), 1.0);
}
