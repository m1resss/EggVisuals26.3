package egg.client.render.shader;

import com.mojang.renderpearl.api.buffers.GpuBuffer;

import net.minecraft.client.renderer.DynamicGpuDataStorageMapped;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.DynamicGpuDataStorage;

public final class FlameUniformStorage {
    private static final int CAPACITY = 64;
    private static DynamicGpuDataStorage<FlameUniforms> storage;

    private FlameUniformStorage() {
    }

    public static void init() {
        if (storage == null) {
            String string = "EggFlame";
            storage = new DynamicGpuDataStorageMapped<>(string, 48, GpuBuffer.USAGE_UNIFORM, 64);
        }
    }

    public static GpuBufferSlice write(FlameUniforms flameUniforms) {
        if (storage == null) {
            init();
        }

        return storage.writeData(flameUniforms);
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
