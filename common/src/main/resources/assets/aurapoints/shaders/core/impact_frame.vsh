#version 150

in vec3 Position;
in vec2 UV0;

uniform sampler2D Sampler0;

out vec2 uv;
flat out vec2 light;

// How bright this picture is on the whole (mean, spread), so a night scene gets its black and white as well as a day scene.
void main() {
	gl_Position = vec4(Position, 1.0);
	uv = UV0;
	float sum = 0.0, sq = 0.0;
	for (int x = 0; x < 12; x++) for (int y = 0; y < 8; y++) {
		float l = dot(textureLod(Sampler0, (vec2(x, y) + 0.5) / vec2(12.0, 8.0), 0.0).rgb, vec3(0.299, 0.587, 0.114));
		sum += l;
		sq += l * l;
	}
	float mean = sum / 96.0;
	light = vec2(mean, sqrt(max(0.0, sq / 96.0 - mean * mean)));
}
