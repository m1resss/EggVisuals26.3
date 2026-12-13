package egg.client.render.shader;

import com.mojang.renderpearl.api.buffers.GpuBuffer;

import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.DynamicGpuDataStorage;

public final class CausticUniformStorage {
    private static final int CAPACITY = 64;
    private static DynamicGpuDataStorage<CausticUniforms> storage;

    private CausticUniformStorage() {
    }

    public static void init() {
        if (storage == null) {
            String string = "CausticUniforms";
            storage = new DynamicGpuDataStorageMapped<>(string, CausticUniforms.BLOCK_SIZE, GpuBuffer.USAGE_UNIFORM, CAPACITY);
        }
    }

    public static GpuBufferSlice write(CausticUniforms uniforms) {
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
