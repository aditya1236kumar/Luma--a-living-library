package com.luma.documents;

import java.util.ArrayList;
import java.util.List;

final class TextChunks {
    static final int MAX_TEXT = 2_000_000;
    static final int MAX_PAGES = 500;
    record Chunk(int index, int page, String content) {}
    static final class Rejected extends RuntimeException {
        Rejected(String code) { super(code); }
    }

    static List<Chunk> split(List<String> pages, int size, int overlap) {
        if (size <= 0 || overlap < 0 || overlap >= size) throw new IllegalArgumentException("Invalid overlap");
        List<Chunk> chunks = new ArrayList<>();
        int length = 0;
        for (int i = 0; i < pages.size(); i++) {
            String raw = pages.get(i);
            length += raw.length();
            if (length > MAX_TEXT) throw new Rejected("TEXT_LIMIT");
            String text = raw.replace("\r\n","\n").replace('\r','\n')
                    .replaceAll("[\\p{Cc}&&[^\\n]]", " ").replaceAll("[\\p{Zs}\\t]+", " ")
                    .replaceAll("\\n{3,}", "\n\n").strip();
            // Split in Unicode code points. Overlap never crosses a page boundary.
            int[] points = text.codePoints().toArray();
            for (int from = 0; from < points.length;) {
                int count = Math.min(size, points.length - from);
                if (size >= 64 && from + count < points.length) {
                    int word = 0;
                    for (int pos = count; pos > Math.max(overlap, size * 2 / 3); pos--) {
                        if (!Character.isWhitespace(points[from + pos])) continue;
                        if (word == 0) word = pos;
                        if (".!?。！？".indexOf(points[from + pos - 1]) >= 0 || points[from + pos] == '\n') {
                            word = pos;
                            break;
                        }
                    }
                    if (word > 0) count = word;
                }
                String part = new String(points, from, count);
                if (!part.isBlank()) chunks.add(new Chunk(chunks.size(), i + 1, part));
                if (chunks.size() > 10000) throw new Rejected("TEXT_LIMIT");
                if (from + count == points.length) break;
                from += count - overlap;
            }
        }
        if (chunks.isEmpty()) throw new Rejected("NO_TEXT");
        return chunks;
    }
}
