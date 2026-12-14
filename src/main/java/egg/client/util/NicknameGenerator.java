package egg.client.util;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;
import java.util.Random;

final class NicknameGenerator {
    private static final String[] START = "ka mi rei so va shu lu ki no ri ze yo ta mai ni a eli ko ra ve shi teo yu".split(" ");
    private static final String[] MID = "na ri lo ke mi sa yu ru ra vi ne li ko nu".split(" ");
    private static final String[] END = "ro zen rin ski kai len sei ra vi lyn on to ri rus ren nyx ku shi vel zo xo nari".split(" ");
    private static final String[] MOOD = "Velvet Paper Honey Pixel Dusk Quiet Mango Indigo Ivory Tiny Lazy Lunar Glass Cosmic Cloud Polar Blue Lucky Peach Mint Soft".split(" ");
    private static final String[] OBJECT = "Orbit Echo Kite Moth Rain Wave Bloom Comet Soda Vinyl Halo Fern Toast Meadow Sun Dust Dream Arcade Mist Creek Moon Signal".split(" ");
    private static final String[] ANIMAL = "Otter Manta Gecko Raccoon Crow Panda Koala Lynx Bunny Capybara Ferret Koi Owl Wisp Kiwi Finch Shark Fox Seal".split(" ");
    private static final String[] ACTION = "sleepy lost tiny crispy cozy shy sleepyhead flying sneaky happy moody dizzy".split(" ");
    private static final String[] SLANG = "Kot Gus Enot Pelmen Hleb Baton Karas Pirog Keks Shmel Bobr Kotlet Pingvin Krab Sirnik".split(" ");
    private static final String[] PLACE = "NaLune VTapkah BezSna VShapke NaSkile VChate NaBaze NaDache VOblake NaBisu NaPvP".split(" ");
    private static final String[] DIGITAL = "jpeg wav exe zip png mp3 log dev vhs gif txt fm".split(" ");
    private static final String[] PREFIX = "hey its just not real callme im".split(" ");
    private final Random random = new Random();
    private final ArrayDeque<String> recent = new ArrayDeque<>();
    private final ArrayDeque<Integer> styles = new ArrayDeque<>();

    String next(List<String> saved) {
        for (int attempt = 0; attempt < 96; attempt++) {
            int style = random.nextInt(8);
            if (styles.contains(style)) continue;
            String name = switch (style) {
                case 0 -> invented();
                case 1 -> pick(MOOD) + pick(OBJECT);
                case 2 -> pick(ACTION) + pick(ANIMAL);
                case 3 -> pick(SLANG) + pick(PLACE);
                case 4 -> (pick(OBJECT) + "_" + pick(DIGITAL)).toLowerCase(Locale.ROOT);
                case 5 -> pick(PREFIX) + capital(invented());
                case 6 -> capital(pick(START) + pick(MID) + pick(END));
                default -> pick(random.nextBoolean() ? ANIMAL : OBJECT) + (random.nextBoolean() ? "_" : "")
                        + random.nextInt(1, 1000);
            };
            if (name.length() < 3 || name.length() > 16 || recent.contains(name.toLowerCase(Locale.ROOT))
                    || saved.stream().anyMatch(name::equalsIgnoreCase)) continue;
            styles.addLast(style);
            if (styles.size() > 4) styles.removeFirst();
            recent.addLast(name.toLowerCase(Locale.ROOT));
            if (recent.size() > 128) recent.removeFirst();
            return name;
        }
        // Bounded fallback for an unusually large saved list.
        String base = capital(pick(START) + pick(END));
        for (int i = 0; i <= saved.size() + recent.size(); i++) {
            String suffix = Integer.toString(i, 36);
            String name = base + "_" + suffix;
            if (!recent.contains(name.toLowerCase(Locale.ROOT)) && saved.stream().noneMatch(name::equalsIgnoreCase)) {
                recent.addLast(name.toLowerCase(Locale.ROOT));
                if (recent.size() > 128) recent.removeFirst();
                return name;
            }
        }
        throw new IllegalStateException("Nickname pool exhausted");
    }

    private String invented() {
        return pick(START) + (random.nextBoolean() ? pick(MID) : "") + pick(END);
    }

    private String pick(String[] words) { return words[random.nextInt(words.length)]; }
    private static String capital(String word) { return Character.toUpperCase(word.charAt(0)) + word.substring(1); }
}
