package egg.client.render.shader;

import com.mojang.renderpearl.api.buffers.GpuBuffer;

import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.DynamicGpuDataStorage;

public final class AccumBlurUniformStorage {
    private static DynamicGpuDataStorage<AccumBlurUniforms> storage;

    private AccumBlurUniformStorage() {
    }

    public static void init() {
        if (storage == null) {
            storage = new DynamicGpuDataStorageMapped<>("EggAccumBlur", 16, GpuBuffer.USAGE_UNIFORM, 16);
        }
    }

    public static GpuBufferSlice write(AccumBlurUniforms uniforms) {
        if (storage == null) {
            init();
        }
        return storage.writeData(uniforms);
    }

    public static void clear() {
        if (storage != null) {
            storage.endFrame();
        }
    }

    public static void close() {
        if (storage != null) {
            storage.close();
            storage = null;
        }
    }
}
