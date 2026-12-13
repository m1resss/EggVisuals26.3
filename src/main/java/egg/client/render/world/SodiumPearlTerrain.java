package egg.client.render.world;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import egg.client.EggClient;
import egg.client.render.shader.GlStateSnapshot;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.OptionalDouble;

public final class SodiumPearlTerrain {
    public static final boolean LOADED = FabricLoader.getInstance().isModLoaded("sodium");
    private static final String SODIUM = "net.caffeinemc.mods.sodium.client.";
    private static final int RADIUS = 6;

    private static Access access;
    private static boolean failed;

    private SodiumPearlTerrain() {}

    public static boolean render(Matrix4f view, Matrix4f projection, Vec3 position) {
        if (!LOADED || failed) return false;
        try {
            if (access == null) access = new Access();
            return access.render(view, projection, position);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            failed = true;
            EggClient.LOGGER.warn("PearlPredict could not render the Sodium camera", exception);
            return false;
        }
    }

    private record VisibleSection(Object region, int index, double distance) {}

    private static final class Access {
        private final Class<?> renderManagerType = sodium("render.chunk.RenderSectionManager");
        private final Class<?> worldRendererType = sodium("render.SodiumWorldRenderer");
        private final Class<?> matricesType = sodium("render.chunk.ChunkRenderMatrices");
        private final Class<?> sectionType = sodium("render.chunk.RenderSection");
        private final Class<?> storageType = sodium("render.chunk.storage.SectionStorage");
        private final Class<?> regionType = sodium("render.chunk.region.RenderRegion");
        private final Class<?> listType = sodium("render.chunk.lists.ChunkRenderList");
        private final Class<?> listsType = sodium("render.chunk.lists.SortedRenderLists");
        private final Class<?> passType = sodium("render.chunk.terrain.TerrainRenderPass");
        private final Class<?> passesType = sodium("render.chunk.terrain.DefaultTerrainRenderPasses");
        private final Class<?> fogType = sodium("util.FogParameters");

        private final Method worldInstance = worldRendererType.getMethod("instanceNullable");
        private final Field sectionManager = field(worldRendererType, "renderSectionManager");
        private final Field lastFog = field(worldRendererType, "lastFogParameters");
        private final Method renderLayer = worldRendererType.getMethod("renderLayer", matricesType, passType,
                double.class, double.class, double.class, fogType, GpuSampler.class, RenderPass.class, OitStage.class);
        private final Field sectionStorage = field(renderManagerType, "renderSections");
        private final Field renderLists = field(renderManagerType, "renderLists");
        private final Field uniformBufferManager = field(worldRendererType, "uniformBufferManager");
        private final Method prepareChunkRendering = worldRendererType.getMethod("prepareChunkRendering", matricesType, double.class, double.class, double.class);
        private final Class<?> ubmType = sodium("render.chunk.UniformBufferManager");
        private final Field ubmHasUpdated = field(ubmType, "hasUpdatedThisFrame");
        private final Field ubmUniformData = field(ubmType, "uniformData");
        private final Method getFrame = renderManagerType.getMethod("getFrame");
        private final Method getCurrentSection = storageType.getMethod("getCurrent", long.class);
        private final Method sectionIsBuilt = sectionType.getMethod("isBuilt");
        private final Method sectionIndex = sectionType.getMethod("getSectionIndex");
        private final Method sectionRegion = sectionType.getMethod("getRegion");
        private final Method clearBatches = regionType.getMethod("clearAllCachedBatches");
        private final Method resetList = listType.getMethod("reset", int.class);
        private final Method addSection = listType.getMethod("add", int.class);
        private final Constructor<?> listConstructor = listType.getConstructor(regionType);
        private final Constructor<?> listsConstructor = constructor(listsType, ObjectArrayList.class);
        private final Constructor<?> matricesConstructor = matricesType.getConstructor(Matrix4fc.class, Matrix4fc.class);
        private final Object[] passes = { passesType.getField("SOLID").get(null), passesType.getField("CUTOUT").get(null),
                passesType.getField("TRANSLUCENT").get(null) };
        private final Object irisApi;
        private final Method irisShadersActive;

        private Access() throws ReflectiveOperationException {
            if (FabricLoader.getInstance().isModLoaded("iris")) {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisApi = api.getMethod("getInstance").invoke(null);
                irisShadersActive = api.getMethod("isShaderPackInUse");
            } else {
                irisApi = null;
                irisShadersActive = null;
            }
        }

        private boolean render(Matrix4f view, Matrix4f projection, Vec3 position) throws ReflectiveOperationException {
            if (irisShadersActive != null && (boolean) irisShadersActive.invoke(irisApi)) return false;
            RenderTarget target = PearlCameraRenderer.getActiveTarget();
            if (target == null || target.getColorTextureView() == null || target.getDepthTextureView() == null) {
                return false;
            }
            Object renderer = worldInstance.invoke(null);
            if (renderer == null) return false;
            Object manager = sectionManager.get(renderer);
            Object fog = lastFog.get(renderer);
            Object ubm = uniformBufferManager.get(renderer);
            if (manager == null || fog == null || ubm == null) return false;

            Object storage = sectionStorage.get(manager);
            if (storage == null) return false;
            var visible = findVisibleSections(storage, view, projection, position);
            if (visible.isEmpty()) return false;
            int currentFrame = (int) getFrame.invoke(manager);
            var regionLists = new LinkedHashMap<Object, Object>();
            for (VisibleSection section : visible) {
                Object list = regionLists.get(section.region());
                if (list == null) {
                    list = listConstructor.newInstance(section.region());
                    resetList.invoke(list, currentFrame);
                    regionLists.put(section.region(), list);
                }
                addSection.invoke(list, section.index());
            }

            Object previewLists = listsConstructor.newInstance(new ObjectArrayList<>(regionLists.values()));
            Object originalLists = renderLists.get(manager);
            Object matrices = matricesConstructor.newInstance(projection, view);
            GpuSampler sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            boolean prevUpdated = ubmHasUpdated.getBoolean(ubm);
            Object prevUniformData = ubmUniformData.get(ubm);
            GlStateSnapshot glState = GlStateSnapshot.capture();
            try {
                for (Object region : regionLists.keySet()) clearBatches.invoke(region);
                renderLists.set(manager, previewLists);
                prepareChunkRendering.invoke(renderer, matrices, position.x, position.y, position.z);
                ubmHasUpdated.setBoolean(ubm, false);
                try (RenderPass cmdPass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                        () -> "Egg sodium pearl terrain",
                        target.getColorTextureView(), Optional.empty(),
                        target.getDepthTextureView(), OptionalDouble.empty())) {
                    RenderSystem.bindDefaultUniforms(cmdPass);
                    for (Object pass : passes) {
                        renderLayer.invoke(renderer, matrices, pass, position.x, position.y, position.z, fog, sampler, cmdPass, null);
                    }
                }
            } finally {
                try {
                    ubmUniformData.set(ubm, prevUniformData);
                    ubmHasUpdated.setBoolean(ubm, prevUpdated);
                    renderLists.set(manager, originalLists);
                    for (Object region : regionLists.keySet()) clearBatches.invoke(region);
                } finally {
                    glState.restore();
                }
            }
            return true;
        }

        private ArrayList<VisibleSection> findVisibleSections(Object storage, Matrix4f view,
                                                               Matrix4f projection, Vec3 position) throws ReflectiveOperationException {
            Frustum frustum = new Frustum(view, projection);
            frustum.prepare(position.x, position.y, position.z);
            SectionPos center = SectionPos.of(position);
            var visible = new ArrayList<VisibleSection>();
            for (int x = center.x() - RADIUS; x <= center.x() + RADIUS; x++) {
                for (int y = center.y() - RADIUS; y <= center.y() + RADIUS; y++) {
                    for (int z = center.z() - RADIUS; z <= center.z() + RADIUS; z++) {
                        Object section = getCurrentSection.invoke(storage, SectionPos.asLong(x, y, z));
                        if (section == null || !(boolean) sectionIsBuilt.invoke(section)) continue;
                        AABB bounds = new AABB(x * 16, y * 16, z * 16, x * 16 + 16, y * 16 + 16, z * 16 + 16);
                        if (!frustum.isVisible(bounds)) continue;
                        visible.add(new VisibleSection(sectionRegion.invoke(section), (int) sectionIndex.invoke(section),
                                bounds.getCenter().distanceToSqr(position)));
                    }
                }
            }
            visible.sort(Comparator.comparingDouble(VisibleSection::distance));
            return visible;
        }
    }

    private static Class<?> sodium(String name) throws ClassNotFoundException {
        return Class.forName(SODIUM + name);
    }

    private static Field field(Class<?> owner, String name) throws NoSuchFieldException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Constructor<?> constructor(Class<?> owner, Class<?> argument) throws NoSuchMethodException {
        Constructor<?> constructor = owner.getDeclaredConstructor(argument);
        constructor.setAccessible(true);
        return constructor;
    }
}
