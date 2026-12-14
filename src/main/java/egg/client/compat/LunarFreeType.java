package egg.client.compat;

import org.lwjgl.system.Configuration;
import java.io.IOException;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.zip.ZipFile;

public final class LunarFreeType {
    // Minecraft 26.3, Mojang's LWJGL 3.4.3 FreeType build (Windows x64).
    private static final String VERSION = "3.4.3-mojang-2.15.0";
    private static final String DLL = "windows/x64/org/lwjgl/freetype/freetype.dll";
    private static final String SHA256 = "cf79a6c3b6e8466fa9124ac795a6753512f6a715a768dc7d59b1de22ba19345b";
    private static final System.Logger LOG = System.getLogger("egg");

    private LunarFreeType() {}

    public static void configure() {
        if (!System.getProperty("os.name","").startsWith("Windows")
                || !"amd64".equalsIgnoreCase(System.getProperty("os.arch"))) return;
        String home = System.getProperty("java.home","").replace('\\','/').toLowerCase(Locale.ROOT);
        if (!home.contains("/.lunarclient/") && !System.getProperty("user.dir","").toLowerCase(Locale.ROOT).contains(".lunarclient")) return;
        try {
            // The JRE's freetype.dll can win the Windows name lookup and lacks FT_Get_BDF_Charset_ID.
            // Set the LWJGL binding before Minecraft builds its first TrueType glyph provider.
            String appData = System.getenv("APPDATA");
            String local = System.getenv("LOCALAPPDATA");
            if (appData == null || local == null) return;
            Path dir = Path.of(local,"EggVisuals","natives",VERSION);
            Path file = dir.resolve("egg-freetype-x64.dll");
            if (!Files.isRegularFile(file) || !valid(Files.readAllBytes(file))) {
                Path jar = Path.of(appData,".minecraft","libraries","org","lwjgl","lwjgl-freetype",
                        VERSION,"lwjgl-freetype-"+VERSION+"-natives-windows.jar");
                byte[] bytes;
                try (ZipFile zip = new ZipFile(jar.toFile())) {
                    var entry = zip.getEntry(DLL);
                    if (entry == null || entry.getSize() > 5_000_000) throw new IOException("Missing FreeType native");
                    try (var in = zip.getInputStream(entry)) { bytes = in.readNBytes(5_000_001); }
                }
                if (!valid(bytes)) throw new IOException("Unexpected Minecraft FreeType checksum");
                Files.createDirectories(dir);
                Path tmp=Files.createTempFile(dir,"freetype-",".tmp");
                try {
                    Files.write(tmp,bytes);
                    Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
                } finally { Files.deleteIfExists(tmp); }
            }
            Configuration.FREETYPE_LIBRARY_NAME.set(file.toAbsolutePath().toString());
            LOG.log(System.Logger.Level.INFO,"[Egg Visual] Selected Minecraft FreeType for Lunar");
        } catch (IOException | NoSuchAlgorithmException | RuntimeException | LinkageError failure) {
            LOG.log(System.Logger.Level.WARNING,"[Egg Visual] Unable to select Minecraft FreeType",failure);
        }
    }

    private static boolean valid(byte[] bytes) throws NoSuchAlgorithmException {
        return SHA256.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
    }
}
