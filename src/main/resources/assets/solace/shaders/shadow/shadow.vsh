#version 330 core

#import <sodium:include/chunk_vertex.glsl>
#import <sodium:include/chunk_material.glsl>
#import <solace:include/solace_common.glsl>

out vec2 v_TexCoord;
out float v_VertexAlpha;
flat out uint v_Material;

uniform mat4 u_ShadowMatrix;
uniform vec3 u_RegionOffset;
uniform vec2 u_TexCoordShrink;

uniform vec3 u_SolaceCameraMod;
uniform float u_SolaceTime;
uniform float u_SolaceRainStrength;
uniform float u_SolaceWaveStrength;

uvec3 _get_relative_chunk_coord(uint pos) {
    return uvec3(pos) >> uvec3(5u, 0u, 2u) & uvec3(7u, 3u, 7u);
}

vec3 _get_draw_translation(uint pos) {
    return _get_relative_chunk_coord(pos) * vec3(16.0);
}

void main() {
    _vert_init();

    vec3 translation = u_RegionOffset + _get_draw_translation(_draw_id);
    vec3 position = _vert_position + translation;

    position = solaceApplyWaving(
        position,
        u_SolaceCameraMod,
        _material_params,
        u_SolaceTime,
        u_SolaceRainStrength,
        u_SolaceWaveStrength
    );

    gl_Position = u_ShadowMatrix * vec4(position, 1.0);
    v_TexCoord = (_vert_tex_diffuse_coord_bias * u_TexCoordShrink) + _vert_tex_diffuse_coord;
    v_VertexAlpha = _vert_color.a;
    v_Material = _material_params;
}
