package dev.synapseplayer.perception;

import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Scans the Minecraft world around a {@link SynapseServerPlayer} with bounded radius and zero-GC block cursors
 * to produce a token-efficient {@link SensorySnapshot}.
 */
public final class WorldPerceptionScanner {

    private WorldPerceptionScanner() {
    }

    public static SensorySnapshot capture(
            SynapseServerPlayer player,
            String modeId,
            int blockRadius,
            int entityRadius,
            String activeSkillDesc,
            String lastOutcome
    ) {
        ServerLevel level = player.serverLevel();
        BlockPos origin = player.blockPosition();

        long timeOfDay = level.getDayTime() % 24000L;
        boolean isNight = timeOfDay >= 12500L && timeOfDay <= 23500L;
        String weather = level.isThundering() ? "thunder" : (level.isRaining() ? "rain" : "clear");
        String dimension = level.dimension().location().getPath();
        String biome = level.getBiome(origin).unwrapKey()
                .map(k -> k.location().getPath())
                .orElse("unknown");

        // Summarize inventory counts cleanly
        Map<String, Integer> invCounts = new LinkedHashMap<>();
        var inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack stack = inv.items.get(i);
            if (!stack.isEmpty()) {
                String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
                invCounts.merge(id, stack.getCount(), Integer::sum);
            }
        }
        String mainHand = inv.getSelected().isEmpty()
                ? "empty"
                : BuiltInRegistries.ITEM.getKey(inv.getSelected().getItem()).getPath();

        // Scan nearby entities
        List<SensorySnapshot.EntitySighting> players = new ArrayList<>();
        List<SensorySnapshot.EntitySighting> hostiles = new ArrayList<>();
        List<SensorySnapshot.EntitySighting> passives = new ArrayList<>();
        List<SensorySnapshot.EntitySighting> drops = new ArrayList<>();

        AABB scanBox = player.getBoundingBox().inflate(entityRadius, 12, entityRadius);
        List<Entity> nearby = level.getEntities(player, scanBox, e -> !e.isRemoved() && !e.isSpectator());
        for (Entity entity : nearby) {
            double dist = Math.sqrt(player.distanceToSqr(entity));
            String dir = cardinalDirection(player.getX(), player.getZ(), entity.getX(), entity.getZ());
            int ex = entity.getBlockX();
            int ey = entity.getBlockY();
            int ez = entity.getBlockZ();

            if (entity instanceof Player otherPlayer) {
                players.add(new SensorySnapshot.EntitySighting(
                        otherPlayer.getScoreboardName(), "player", dist, dir, ex, ey, ez, otherPlayer.getHealth()));
            } else if (entity instanceof Monster hostile) {
                String typeId = BuiltInRegistries.ENTITY_TYPE.getKey(hostile.getType()).getPath();
                hostiles.add(new SensorySnapshot.EntitySighting(
                        hostile.getName().getString(), typeId, dist, dir, ex, ey, ez, hostile.getHealth()));
            } else if (entity instanceof Animal animal) {
                String typeId = BuiltInRegistries.ENTITY_TYPE.getKey(animal.getType()).getPath();
                passives.add(new SensorySnapshot.EntitySighting(
                        animal.getName().getString(), typeId, dist, dir, ex, ey, ez, animal.getHealth()));
            } else if (entity instanceof ItemEntity drop && !drop.getItem().isEmpty()) {
                String itemId = BuiltInRegistries.ITEM.getKey(drop.getItem().getItem()).getPath() + "x" + drop.getItem().getCount();
                drops.add(new SensorySnapshot.EntitySighting(itemId, "item", dist, dir, ex, ey, ez, 0));
            }
        }

        Comparator<SensorySnapshot.EntitySighting> byDistance = Comparator.comparingDouble(SensorySnapshot.EntitySighting::distance);
        players.sort(byDistance);
        hostiles.sort(byDistance);
        passives.sort(byDistance);
        drops.sort(byDistance);

        Map<String, String> poiMap = scanPointsOfInterest(level, origin, blockRadius);

        return new SensorySnapshot(
                player.getScoreboardName(),
                modeId,
                dimension,
                biome,
                timeOfDay,
                isNight,
                weather,
                origin.getX(),
                origin.getY(),
                origin.getZ(),
                player.getHealth(),
                player.getMaxHealth(),
                player.getFoodData().getFoodLevel(),
                player.getFoodData().getSaturationLevel(),
                player.isOnFire(),
                player.isInWater(),
                mainHand,
                invCounts,
                players,
                hostiles,
                passives,
                drops,
                poiMap,
                activeSkillDesc,
                lastOutcome
        );
    }

    private static Map<String, String> scanPointsOfInterest(ServerLevel level, BlockPos origin, int radius) {
        Map<String, BlockPos> closestPos = new LinkedHashMap<>();
        Map<String, Double> closestDistSq = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();

        int verticalRadius = Math.min(8, radius);
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        for (int dy = -verticalRadius; dy <= verticalRadius; dy++) {
            int y = origin.getY() + dy;
            if (y < level.getMinBuildHeight() || y >= level.getMaxBuildHeight()) continue;

            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    cursor.set(origin.getX() + dx, y, origin.getZ() + dz);
                    BlockState state = level.getBlockState(cursor);
                    if (state.isAir()) continue;

                    String category = classifyNotableBlock(state);
                    if (category == null) continue;

                    double distSq = dx * dx + dy * dy + dz * dz;
                    counts.merge(category, 1, Integer::sum);
                    Double prev = closestDistSq.get(category);
                    if (prev == null || distSq < prev) {
                        closestDistSq.put(category, distSq);
                        closestPos.put(category, cursor.immutable());
                    }
                }
            }
        }

        Map<String, String> formatted = new LinkedHashMap<>();
        for (Map.Entry<String, BlockPos> entry : closestPos.entrySet()) {
            String key = entry.getKey();
            BlockPos pos = entry.getValue();
            double dist = Math.sqrt(closestDistSq.get(key));
            int count = counts.getOrDefault(key, 1);
            formatted.put(key, String.format("%d nearby (closest %.1fm at %d,%d,%d)",
                    count, dist, pos.getX(), pos.getY(), pos.getZ()));
        }
        return formatted;
    }

    private static String classifyNotableBlock(BlockState state) {
        Block block = state.getBlock();
        if (state.is(BlockTags.LOGS)) {
            return BuiltInRegistries.BLOCK.getKey(block).getPath();
        }
        if (block == Blocks.CRAFTING_TABLE) return "crafting_table";
        if (block == Blocks.FURNACE || block == Blocks.BLAST_FURNACE) return "furnace";
        if (block == Blocks.CHEST || block == Blocks.BARREL) return "chest";
        if (state.is(BlockTags.BEDS)) return "bed";
        if (block == Blocks.WATER) return "water";
        if (block == Blocks.LAVA) return "LAVA_DANGER";
        if (block == Blocks.TORCH || block == Blocks.WALL_TORCH) return "torch";

        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        String path = id.getPath();
        if (path.endsWith("_ore") || path.equals("ancient_debris")) {
            return path;
        }
        return null;
    }

    public static String cardinalDirection(double fromX, double fromZ, double toX, double toZ) {
        double dx = toX - fromX;
        double dz = toZ - fromZ;
        if (Math.abs(dx) < 0.5 && Math.abs(dz) < 0.5) {
            return "HERE";
        }
        double angle = Math.toDegrees(Math.atan2(dz, dx)); // 0=E, 90=S, -90=N, 180=W
        if (angle < 0) angle += 360.0;
        if (angle >= 337.5 || angle < 22.5) return "E";
        if (angle < 67.5) return "SE";
        if (angle < 112.5) return "S";
        if (angle < 157.5) return "SW";
        if (angle < 202.5) return "W";
        if (angle < 247.5) return "NW";
        if (angle < 292.5) return "N";
        return "NE";
    }
}
