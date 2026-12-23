#version 330 core

#import <sodium:include/fog.glsl>
#import <sodium:include/chunk_vertex.glsl>
#import <sodium:include/chunk_matrices.glsl>
#import <sodium:include/chunk_material.glsl>
#import <solace:include/solace_common.glsl>

out vec4 v_Color;
out vec4 v_BaseColor;
out vec2 v_LightCoord;
out vec2 v_TexCoord;
out vec3 v_WorldRelPos;
out float v_FoliageFlag;
out float v_EmissiveFlag;

out float v_MaterialMipBias;
#ifdef USE_FRAGMENT_DISCARD
out float v_MaterialAlphaCutoff;
#endif

#ifdef USE_FOG
out float v_FragDistance;
#endif

uniform int u_FogShape;
uniform vec3 u_RegionOffset;
uniform vec2 u_TexCoordShrink;

uniform sampler2D u_LightTex;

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

#ifdef USE_FOG
    v_FragDistance = getFragDistance(u_FogShape, position);
#endif

    gl_Position = u_ProjectionMatrix * u_ModelViewMatrix * vec4(position, 1.0);

    v_BaseColor = _vert_color;
    v_LightCoord = _vert_tex_light_coord;
    v_Color = _vert_color * texture(u_LightTex, _vert_tex_light_coord);
    v_TexCoord = (_vert_tex_diffuse_coord_bias * u_TexCoordShrink) + _vert_tex_diffuse_coord;
    v_WorldRelPos = position;
    v_FoliageFlag = ((_material_params & (SOLACE_MAT_WAVING_LEAVES | SOLACE_MAT_WAVING_PLANT)) != 0u) ? 1.0 : 0.0;
    v_EmissiveFlag = ((_material_params & SOLACE_MAT_EMISSIVE) != 0u) ? 1.0 : 0.0;

    v_MaterialMipBias = _material_mip_bias(_material_params);
#ifdef USE_FRAGMENT_DISCARD
    v_MaterialAlphaCutoff = _material_alpha_cutoff(_material_params);
#endif
}
