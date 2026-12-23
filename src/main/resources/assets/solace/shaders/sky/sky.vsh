#version 330 core

out vec2 v_Ndc;

void main() {
    // Fullscreen triangle covering [-1, 1] with zero vertex buffer needed.
    vec2 pos = vec2((gl_VertexID == 1) ? 3.0 : -1.0, (gl_VertexID == 2) ? 3.0 : -1.0);
    v_Ndc = pos;
    gl_Position = vec4(pos, 1.0, 1.0);
}
