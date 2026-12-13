package egg.client.render.shader;

import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;

public final class CustomVertexFormats {
    public static final VertexFormat EMPTY = VertexFormat.builder(0).build();

    public static final VertexFormat POSITION_COLOR_TEX_OVERLAY_LIGHT_NORMAL_LINE_WIDTH = VertexFormat.builder(0)
        .addAttribute("Position", GpuFormat.RGB32_FLOAT)
        .addAttribute("Color", GpuFormat.RGBA8_UNORM)
        .addAttribute("UV0", GpuFormat.RG32_FLOAT)
        .addAttribute("UV1", GpuFormat.RG16_SINT)
        .addAttribute("UV2", GpuFormat.RG16_SINT)
        .addAttribute("Normal", GpuFormat.RGBA8_SNORM)
        .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
        .build();

    public static final VertexFormat POSITION_TEX_COLOR_LIGHT_LINE_WIDTH = VertexFormat.builder(0)
        .addAttribute("Position", GpuFormat.RGB32_FLOAT)
        .addAttribute("UV0", GpuFormat.RG32_FLOAT)
        .addAttribute("Color", GpuFormat.RGBA8_UNORM)
        .addAttribute("UV2", GpuFormat.RG16_SINT)
        .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
        .build();

    public static final VertexFormat POSITION_TEX_LINE_WIDTH = VertexFormat.builder(0)
        .addAttribute("Position", GpuFormat.RGB32_FLOAT)
        .addAttribute("UV0", GpuFormat.RG32_FLOAT)
        .addAttribute("LineWidth", GpuFormat.R32_FLOAT)
        .build();

    private CustomVertexFormats() {
    }
}
