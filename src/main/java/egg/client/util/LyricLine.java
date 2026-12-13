package egg.client.util;

import java.util.List;

public record LyricLine(long timeMs, String text, List<WordCue> wordCues) implements Comparable<LyricLine> {
    public LyricLine(long timeMs, String text) {
        this(timeMs, text, List.of());
    }

    @Override
    public int compareTo(LyricLine o) {
        return Long.compare(this.timeMs, o.timeMs);
    }

    public record WordCue(int textOffset, long timeMs) {}
}
