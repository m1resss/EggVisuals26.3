package egg.client.module;

import egg.client.module.combat.HitColor;

import egg.client.module.misc.ClientSettings;

import egg.client.module.misc.StreamerMode;
import egg.client.module.movement.Sprint;

import egg.client.module.player.*;

import egg.client.module.render.*;
import java.util.*;
import net.minecraft.client.Minecraft;

public class ModuleManager {

    private static ModuleManager instance;

    private final List<Module> modules = new ArrayList<>();

    private final Map<Class<? extends Module>, Module> moduleClassMap = new HashMap<>();

    public ModuleManager() {

        register(new HitColor());

        register(new egg.client.module.combat.HitSounds());

        register(new Sprint());

        register(new Interface());
        register(new Hotbar());

        register(new PotionHUD());
        register(new Cooldowns());
        register(new ArmorHUD());
        register(new Keybinds());
        register(new EventTracker());
        register(new MotionBlur());
        register(new Animations());

        register(new FullBright());

        register(new NoRender());

        register(new Crosshair());

        register(new HitReach());
        register(new BeastHelper());

        register(new Hitmarker());

        register(new ItemPhysic());

        register(new TargetESP());
        register(new NameTags());
        register(new Hearts());
        register(new AppleSkin());

        register(new ViewModel());
        register(new SwingAnimation());
        register(new HandVapor());
        register(new HMI());
        register(new LeftHand());

        register(new AspectRatio());

        register(new BreakBlock());
        register(new BlockOverlay());

        register(new SmoothEat());

        register(new TotemPop());

        register(new Trajectories());
        register(new PearlPredict());
        register(new ShulkerPreview());

        register(new CustomHitbox());

        register(new ItemESP());

        register(new ItemRadius());
        register(new LethalZone());
        register(new DamageNumbers());

        register(new TargetHUD());
        register(new ChromeWorld());

        register(new HitParticles());
        register(new HitEffect());
        register(new KillEffect());
        register(new Lyrics());
        register(new Trail());
        register(new JumpCircles());

        register(new egg.client.module.player.InventorySorter());

        register(new FastEXP());

        register(new AutoAccept());

        register(new ItemScroller());
        register(new ContainerSearch());
        register(new ImportantItems());

        register(new SoundReducer());

        register(new ThirdPerson());

        register(new ClientSettings());

        register(new StreamerMode());

        register(new egg.client.module.misc.Globals());
        register(new egg.client.module.misc.Chess());
        register(new egg.client.module.misc.Fun());
        register(new egg.client.module.misc.FakePlayer());

        register(new egg.client.module.render.WorldTweaks());

        register(new egg.client.module.misc.ZakoOptimization());
        register(new egg.client.module.misc.TickSync());
        register(new egg.client.module.misc.DiscordRPC());
        register(new egg.client.module.misc.ServerAssistant());

        register(new egg.client.module.cosmetic.CosmeticsModule());


    }

    public static ModuleManager getInstance() {

        if (instance == null) {

            instance = new ModuleManager();

        }

        return instance;

    }

    private void register(Module module) {

        modules.add(module);

        moduleClassMap.put(module.getClass(), module);

    }

    public List<Module> getModules() {

        return modules;

    }

    public List<Module> getModulesByCategory(Category category) {

        List<Module> list = new ArrayList<>();

        for (Module m : modules) {

            if (m.getCategory() == category) {

                list.add(m);

            }

        }

        return list;

    }

    @SuppressWarnings("unchecked")

    public <T extends Module> T getModule(Class<T> clazz) {

        return (T) moduleClassMap.get(clazz);

    }

    public Module getModuleByName(String name) {

        for (Module m : modules) {

            if (m.getName().equalsIgnoreCase(name)) {

                return m;

            }

        }

        return null;

    }

    public void onTick(Minecraft client) {
        egg.client.module.render.WorldTweaks tweaks = egg.client.module.render.WorldTweaks.getInstance();
        if (tweaks != null) tweaks.tick();

        for (Module m : modules) {

            if (m.isEnabled()) {

                m.onTick(client);

                if (m instanceof BreakBlock bb) {

                    bb.onTick();

                } else if (m instanceof TargetESP te) {

                    te.onTick();

                } else if (m instanceof egg.client.module.misc.Globals gl) {

                    gl.onTick();

                }

            }

        }

    }

    public void onKey(int key, int action) {
        if (action == 1) {
            for (Module m : modules) {
                if (m.isBlocked()) continue;

                if (m.getKey() != 0 && m.getKey() == key) {
                    if (m instanceof LeftHand lh && lh.isHoldMode()) {
                        lh.setEnabled(true);
                    } else if (m instanceof egg.client.module.player.ThirdPerson tp && tp.isHoldMode()) {
                        tp.setEnabled(true);
                    } else {
                        m.toggle();
                    }
                }

                if (m.isEnabled()) {
                    for (egg.client.module.setting.Setting s : m.getSettings()) {
                        if (s instanceof egg.client.module.setting.BindSetting bs && bs.isVisible() && bs.getKey() != 0 && bs.getKey() == key) {
                            bs.trigger();
                        }
                    }
                }
            }
        } else if (action == 0) {
            for (Module m : modules) {
                if (m.isBlocked() || !m.isEnabled()) continue;

                if (m.getKey() != 0 && m.getKey() == key && m instanceof LeftHand lh && lh.isHoldMode()) {
                    lh.setEnabled(false);
                    continue;
                }
                if (m.getKey() != 0 && m.getKey() == key && m instanceof egg.client.module.player.ThirdPerson tp && tp.isHoldMode()) {
                    tp.setEnabled(false);
                    continue;
                }

                for (egg.client.module.setting.Setting s : m.getSettings()) {
                    if (s instanceof egg.client.module.setting.BindSetting bs && bs.isVisible() && bs.getKey() != 0 && bs.getKey() == key) {
                        bs.release();
                    }
                }
            }
        }
    }

}
