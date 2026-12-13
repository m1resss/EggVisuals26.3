package egg.client.render.hud;

import com.google.gson.*;
import egg.client.module.Module;
import egg.client.module.setting.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Editor-local drafts. Only the Done action publishes them to the instance. */
public final class HudPresets {
    private static final Gson JSON=new GsonBuilder().setPrettyPrinting().create();
    private final Path file;
    private JsonObject root=new JsonObject();
    private boolean dirty;
    public boolean unreadable;
    public HudPresets(Path file){
        this.file=file;
        if(Files.exists(file)){
            try{
                root=JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                for(var group:root.entrySet())
                    for(var preset:group.getValue().getAsJsonObject().entrySet())
                        preset.getValue().getAsJsonObject();
            }catch(IOException|RuntimeException ex){
                root=new JsonObject();
                unreadable=true;
            }
        }
    }
    private JsonObject group(Module module){
        String key=module.getName();
        if(!root.has(key))root.add(key,new JsonObject());
        return root.getAsJsonObject(key);
    }
    public List<String> names(Module m){return new ArrayList<>(group(m).keySet());}
    public void delete(Module m,String name){
        if(group(m).remove(name)!=null)dirty=true;
    }
    public void rename(Module m,String old,String name){
        JsonObject presets=group(m);
        if(!presets.has(old)||presets.has(name))return;
        presets.add(name,presets.remove(old));
        dirty=true;
    }

    // Shared island, combat and gameplay options stay outside visual presets.
    private static final Set<String> SHARED=Set.of("Динамик айленд","Размер острова","Подстраивать под босс бар",
            "Раскрывать при смене трека","Цвет фона айленда","Дымка HUD","Блюр HUD","Сила блюра","Цвет градиента HUD",
            "Скрывать в инвентаре","ПВП режим","Режим в бою","Элементы в бою","Размер в бою","Прозрачность в бою",
            "Время боя","Авто-метка","Звук","Только игроки","Таймаут цели","Стрелка у прицела","Радиус стрелки");
    private static boolean included(Module m,Setting s){
        String key=s.getName();
        return !SHARED.contains(key) && !(m.getName().equals("Interface") &&
                (key.equals("Градиент HUD")||key.equals("Сила градиента")));
    }
    public void capture(Module m,String name){
        JsonObject snapshot=new JsonObject();
        for(Setting s:m.getSettings()){
            if(!included(m,s))continue;
            String k=s.getName();
            if(s instanceof BooleanSetting b)snapshot.addProperty(k,b.get());
            if(s instanceof SliderSetting a)snapshot.addProperty(k,a.get());
            if(s instanceof ModeSetting a)snapshot.addProperty(k,a.get());
            if(s instanceof ColorSetting c)snapshot.addProperty(k,c.get());
        }
        group(m).add(name,snapshot);
        dirty=true;
    }
    public void apply(Module m,String name){
        JsonObject values=group(m).getAsJsonObject(name);
        if(values==null)return;
        for(Setting s:m.getSettings()){
            if(!included(m,s))continue;
            JsonElement value=values.get(s.getName());
            if(value==null||!value.isJsonPrimitive())continue;
            JsonPrimitive v=value.getAsJsonPrimitive();
            if(s instanceof BooleanSetting b && v.isBoolean())b.set(v.getAsBoolean());
            if(s instanceof SliderSetting a && v.isNumber() && Double.isFinite(v.getAsDouble()))a.set(v.getAsDouble());
            if(s instanceof ModeSetting a && v.isString())a.set(v.getAsString());
            if(s instanceof ColorSetting c && v.isNumber())c.set(v.getAsInt());
        }
    }
    public void commit() throws IOException{
        if(!dirty)return;
        if(unreadable)throw new IOException("Unreadable HUD preset library");
        Files.createDirectories(file.getParent());
        Path temp=Files.createTempFile(file.getParent(),"hud-presets-",".tmp");
        try{
            Files.writeString(temp,JSON.toJson(root));
            try{Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE);}
            catch(AtomicMoveNotSupportedException ex){Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);}
            dirty=false;
        }finally{Files.deleteIfExists(temp);}
    }
}
