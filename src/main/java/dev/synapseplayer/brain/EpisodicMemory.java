package dev.synapseplayer.brain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Bounded episodic memory ring-buffer plus named landmark storage for an AI player.
 * Keeps LLM prompt context crisp while giving the agent continuity across turns.
 */
public final class EpisodicMemory {

    public record Entry(String kind, String content) {
        public String format() {
            return "[" + kind + "] " + content;
        }
    }

    private final int maxEntries;
    private final Deque<Entry> recentEntries;
    private final Map<String, String> landmarks;

    public EpisodicMemory(int maxEntries) {
        this.maxEntries = Math.max(4, maxEntries);
        this.recentEntries = new ArrayDeque<>(this.maxEntries + 1);
        this.landmarks = new LinkedHashMap<>();
    }

    public synchronized void record(String kind, String content) {
        if (content == null || content.isBlank()) {
            return;
        }
        String sanitized = content.replace('\n', ' ').trim();
        if (sanitized.length() > 220) {
            sanitized = sanitized.substring(0, 217) + "...";
        }
        if (recentEntries.size() >= maxEntries) {
            recentEntries.pollFirst();
        }
        recentEntries.addLast(new Entry(kind, sanitized));
    }

    public synchronized void recordChat(String speaker, String message) {
        record("CHAT", speaker + ": " + message);
    }

    public synchronized void recordSelfReply(String message) {
        record("SELF_CHAT", message);
    }

    public synchronized void recordEvent(String event) {
        record("EVENT", event);
    }

    public synchronized void recordThought(String thought) {
        record("PLAN", thought);
    }

    public synchronized void rememberLandmark(String label, int x, int y, int z) {
        if (label == null || label.isBlank()) {
            return;
        }
        if (landmarks.size() >= 12 && !landmarks.containsKey(label)) {
            String oldestKey = landmarks.keySet().iterator().next();
            landmarks.remove(oldestKey);
        }
        landmarks.put(label.trim(), "(" + x + "," + y + "," + z + ")");
    }

    public synchronized List<Entry> snapshotEntries() {
        return new ArrayList<>(recentEntries);
    }

    public synchronized String formatForPrompt() {
        StringBuilder sb = new StringBuilder();
        if (!landmarks.isEmpty()) {
            sb.append("[LANDMARKS] ");
            boolean first = true;
            for (Map.Entry<String, String> e : landmarks.entrySet()) {
                if (!first) sb.append(", ");
                sb.append(e.getKey()).append('=').append(e.getValue());
                first = false;
            }
            sb.append('\n');
        }
        if (recentEntries.isEmpty()) {
            sb.append("[MEMORY] (no recent history)");
        } else {
            sb.append("[MEMORY]\n");
            for (Entry entry : recentEntries) {
                sb.append("- ").append(entry.format()).append('\n');
            }
        }
        return sb.toString().trim();
    }

    public synchronized void clear() {
        recentEntries.clear();
        landmarks.clear();
    }
}
