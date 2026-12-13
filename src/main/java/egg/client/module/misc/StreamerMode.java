package egg.client.module.misc;

import egg.client.module.Category;
import egg.client.module.Module;
import egg.client.module.setting.BooleanSetting;
import net.minecraft.client.Minecraft;

public class StreamerMode extends Module {
    private final BooleanSetting hideName = new BooleanSetting("Hide Name", true, "Скрывать свой ник в чате и на экране");
    private final BooleanSetting hideAnarchy = new BooleanSetting("Hide Anarchy #", true, "Скрывать номер анархии");

    public StreamerMode() {
        super("StreamerMode", "Скрывает ники игроков и адрес сервера на экране", Category.MISC);
        addSettings(hideName, hideAnarchy);
    }

    public String filterText(String text) {
        if (!isEnabled() || text == null) return text;
        String result = text;
        Minecraft mc = Minecraft.getInstance();
        if (hideName.get() && mc.getUser() != null && mc.getUser().getName() != null) {
            result = result.replaceAll("(?i)" + mc.getUser().getName(), "Protected");
        }
        if (hideAnarchy.get()) {
            result = result.replaceAll("(?i)Анархия-\\d+", "Анархия-???");
            result = result.replaceAll("(?i)Anarchy-\\d+", "Anarchy-???");
        }
        return result;
    }
}
