package dev.synapseplayer.perception;

import java.util.List;
import java.util.Map;
import java.util.StringJoiner;

/**
 * Compact, token-efficient snapshot of what an AI player perceives in the Minecraft world.
 * Immutable and independent of Minecraft world handles so it can be safely handed to async LLM threads.
 */
public record SensorySnapshot(
        String agentName,
        String mode,
        String dimension,
        String biome,
        long timeOfDay,
        boolean isNight,
        String weather,
        int x,
        int y,
        int z,
        float health,
        float maxHealth,
        int foodLevel,
        float saturation,
        boolean onFire,
        boolean inWater,
        String mainHandItem,
        Map<String, Integer> inventoryCounts,
        List<EntitySighting> nearbyPlayers,
        List<EntitySighting> nearbyHostiles,
        List<EntitySighting> nearbyPassives,
        List<EntitySighting> nearbyDrops,
        Map<String, String> nearbyPointsOfInterest,
        String activeSkillDescription,
        String lastActionOutcome
) {

    public record EntitySighting(String name, String type, double distance, String direction, int x, int y, int z, float health) {
        public String formatCompact() {
            if (health > 0) {
                return String.format("%s(%s, %.1fm %s, pos=%d,%d,%d, hp=%.0f)",
                        name, type, distance, direction, x, y, z, health);
            }
            return String.format("%s(%.1fm %s, pos=%d,%d,%d)", name, distance, direction, x, y, z);
        }
    }

    /**
     * Converts the world snapshot into a concise, high-signal structured block for LLM prompts.
     */
    public String toPromptText() {
        StringBuilder sb = new StringBuilder(640);
        sb.append("[SELF] name=").append(agentName)
                .append(" mode=").append(mode)
                .append(" pos=(").append(x).append(',').append(y).append(',').append(z).append(')')
                .append(" dim=").append(dimension)
                .append(" biome=").append(biome)
                .append(" time=").append(isNight ? "NIGHT" : "DAY").append('(').append(timeOfDay).append(')')
                .append(" weather=").append(weather).append('\n');

        sb.append("[VITALS] hp=").append(String.format("%.1f/%.1f", health, maxHealth))
                .append(" food=").append(foodLevel).append("/20")
                .append(" sat=").append(String.format("%.1f", saturation))
                .append(" hand=").append(mainHandItem);
        if (onFire) sb.append(" ON_FIRE!");
        if (inWater) sb.append(" IN_WATER");
        sb.append('\n');

        sb.append("[INVENTORY] ");
        if (inventoryCounts.isEmpty()) {
            sb.append("(empty)");
        } else {
            StringJoiner inv = new StringJoiner(", ");
            int shown = 0;
            for (Map.Entry<String, Integer> e : inventoryCounts.entrySet()) {
                if (shown++ >= 24) {
                    inv.add("...(" + (inventoryCounts.size() - 24) + " more)");
                    break;
                }
                inv.add(e.getKey() + "x" + e.getValue());
            }
            sb.append(inv);
        }
        sb.append('\n');

        appendSightings(sb, "[PLAYERS]", nearbyPlayers, 6);
        appendSightings(sb, "[HOSTILES]", nearbyHostiles, 6);
        appendSightings(sb, "[ANIMALS/MOBS]", nearbyPassives, 5);
        appendSightings(sb, "[DROPS]", nearbyDrops, 5);

        sb.append("[NEARBY_BLOCKS] ");
        if (nearbyPointsOfInterest.isEmpty()) {
            sb.append("(none notable)");
        } else {
            StringJoiner poi = new StringJoiner("; ");
            for (Map.Entry<String, String> e : nearbyPointsOfInterest.entrySet()) {
                poi.add(e.getKey() + "=" + e.getValue());
            }
            sb.append(poi);
        }
        sb.append('\n');

        sb.append("[TASK] current=").append(activeSkillDescription == null ? "idle" : activeSkillDescription)
                .append(" | last_outcome=").append(lastActionOutcome == null ? "none" : lastActionOutcome);

        return sb.toString();
    }

    private static void appendSightings(StringBuilder sb, String header, List<EntitySighting> list, int limit) {
        if (list == null || list.isEmpty()) {
            return;
        }
        sb.append(header).append(' ');
        StringJoiner joiner = new StringJoiner("; ");
        int count = Math.min(limit, list.size());
        for (int i = 0; i < count; i++) {
            joiner.add(list.get(i).formatCompact());
        }
        if (list.size() > limit) {
            joiner.add("+" + (list.size() - limit) + " more");
        }
        sb.append(joiner).append('\n');
    }
}
