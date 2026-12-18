package dev.synapseplayer.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Embodied server-side physics and motor controller for {@link SynapseServerPlayer}.
 * <p>
 * Because vanilla {@code ServerPlayer} normally relies on client-side physics packets,
 * this controller drives realistic walking, sprinting, jumping, swimming, gravity, collision stepping,
 * block-mining progression, block placement, melee combat, eating, and dropped-item pickup directly
 * on the server thread.
 */
public final class AiBodyController {
    private static final double WALK_SPEED = 0.215;
    private static final double SPRINT_SPEED = 0.285;
    private static final double WATER_SPEED = 0.14;
    private static final double GRAVITY = 0.08;
    private static final double JUMP_VELOCITY = 0.42;
    private static final double SWIM_UP_VELOCITY = 0.075;

    private final SynapseServerPlayer player;

    // Intended per-tick locomotion vector (set by active skill or reflex, cleared after physics step)
    private Vec3 moveTarget = null;
    private boolean wantsSprint = false;
    private boolean wantsJump = false;
    private boolean wantsSwimUp = false;
    private boolean lockedLookThisTick = false;

    // Incremental block-breaking state
    private BlockPos miningPos = null;
    private float miningProgress = 0.0f;
    private int lastBreakStage = -1;

    // Incremental eating state
    private int eatingTicksRemaining = 0;
    private int eatingSlot = -1;

    private int jumpCooldownTicks = 0;

    public AiBodyController(SynapseServerPlayer player) {
        this.player = player;
        this.player.setMaxUpStep(0.6f);
    }

    /** Schedules movement toward a world-space point for the current tick. */
    public void steerToward(Vec3 target, boolean sprint) {
        this.moveTarget = target;
        this.wantsSprint = sprint;
    }

    public void requestJump() {
        this.wantsJump = true;
    }

    public void requestSwimUp() {
        this.wantsSwimUp = true;
    }

    public void clearMovement() {
        this.moveTarget = null;
        this.wantsSprint = false;
        this.wantsJump = false;
        this.wantsSwimUp = false;
        this.lockedLookThisTick = false;
    }

    /** Smoothly rotates the AI player's head and body to look at a world point. */
    public void lookAt(Vec3 target) {
        this.lockedLookThisTick = true;
        Vec3 eyes = player.getEyePosition();
        double dx = target.x - eyes.x;
        double dy = target.y - eyes.y;
        double dz = target.z - eyes.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) -(Mth.atan2(dy, horiz) * (180.0 / Math.PI));
        pitch = Mth.clamp(pitch, -89.0f, 89.0f);

        player.setYRot(yaw);
        player.setXRot(pitch);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
    }

    public void lookAt(BlockPos pos) {
        lookAt(Vec3.atCenterOf(pos));
    }

    public void lookAt(Entity entity) {
        lookAt(entity.getEyePosition());
    }

    /**
     * Advances 1 tick of server-side player physics, item pickup, and eating progression.
     */
    public void tickPhysics() {
        if (player.isDeadOrDying() || player.isRemoved()) {
            return;
        }
        if (jumpCooldownTicks > 0) {
            jumpCooldownTicks--;
        }

        // Advance active eating action if underway
        tickEating();

        // Pull nearby dropped items into inventory like a genuine player
        pickupNearbyItems();

        Vec3 vel = player.getDeltaMovement();
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;

        boolean inWater = player.isInWater();
        boolean inLava = player.isInLava();

        if (moveTarget != null) {
            double dx = moveTarget.x - player.getX();
            double dy = moveTarget.y - player.getY();
            double dz = moveTarget.z - player.getZ();
            double horizDist = Math.sqrt(dx * dx + dz * dz);

            if (horizDist > 0.08) {
                double speed = inWater ? WATER_SPEED : (wantsSprint && player.getFoodData().getFoodLevel() > 6 ? SPRINT_SPEED : WALK_SPEED);
                if (isEating()) {
                    speed *= 0.45;
                }
                double dirX = dx / horizDist;
                double dirZ = dz / horizDist;

                // Smooth horizontal acceleration while preserving external knockback partially
                vx = vx * 0.35 + dirX * speed * 0.65;
                vz = vz * 0.35 + dirZ * speed * 0.65;

                // Rotate body naturally in walking direction if not mining/fighting another target
                if (miningPos == null && !lockedLookThisTick) {
                    float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
                    player.setYRot(yaw);
                    player.setYHeadRot(yaw);
                    player.setYBodyRot(yaw);
                }

                // Auto-jump if destination is higher or we collided horizontally into a 1-block ledge
                if ((dy > 0.45 || player.horizontalCollision) && player.onGround() && jumpCooldownTicks == 0) {
                    wantsJump = true;
                }
                if (inWater && dy > 0.15) {
                    wantsSwimUp = true;
                }

                player.setSprinting(wantsSprint && !inWater && !isEating() && player.getFoodData().getFoodLevel() > 6);
                player.causeFoodExhaustion(wantsSprint ? 0.008f : 0.0015f);
            } else {
                vx *= 0.5;
                vz *= 0.5;
                player.setSprinting(false);
            }
        } else {
            double drag = player.onGround() ? 0.55 : 0.91;
            vx *= drag;
            vz *= drag;
            if (Math.abs(vx) < 0.003) vx = 0;
            if (Math.abs(vz) < 0.003) vz = 0;
            player.setSprinting(false);
        }

        // Vertical physics: swimming, jumping, gravity
        if (inWater || inLava) {
            if (wantsSwimUp || wantsJump) {
                vy = Math.min(0.28, vy + SWIM_UP_VELOCITY);
            } else {
                vy = (vy - 0.02) * 0.82;
            }
            vx *= 0.86;
            vz *= 0.86;
        } else {
            if (wantsJump && player.onGround() && jumpCooldownTicks == 0) {
                vy = JUMP_VELOCITY;
                jumpCooldownTicks = 6;
                player.causeFoodExhaustion(0.05f);
            } else {
                vy = (vy - GRAVITY) * 0.98;
            }
        }

        double prevY = player.getY();
        player.setDeltaMovement(vx, vy, vz);
        player.move(MoverType.SELF, player.getDeltaMovement());

        // Apply accurate fall damage on landing
        double dyMoved = player.getY() - prevY;
        if (player.onGround()) {
            if (player.fallDistance > 3.0f && !inWater) {
                player.causeFallDamage(player.fallDistance, 1.0f, player.damageSources().fall());
            }
            player.fallDistance = 0.0f;
            if (player.getDeltaMovement().y < 0) {
                player.setDeltaMovement(player.getDeltaMovement().x, 0.0, player.getDeltaMovement().z);
            }
        } else if (dyMoved < 0 && !inWater) {
            player.fallDistance += (float) (-dyMoved);
        } else if (inWater) {
            player.fallDistance = 0.0f;
        }

        // Update limb swing animation for nearby players observing the AI
        player.calculateEntityAnimation(false);

        // Reset per-tick locomotion intents
        clearMovement();
    }

    /**
     * Mines a block incrementally using real Minecraft tool hardness/speed formulas.
     *
     * @return {@code true} once the block breaks (or is already air).
     */
    public boolean mineBlockTick(BlockPos pos) {
        ServerLevel level = player.serverLevel();
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.getDestroySpeed(level, pos) < 0) {
            resetMining();
            return state.isAir();
        }

        lookAt(pos);
        equipBestToolFor(state);

        if (!pos.equals(miningPos)) {
            resetMining();
            miningPos = pos.immutable();
            miningProgress = 0.0f;
            lastBreakStage = -1;
        }

        // Swing arm visually every 4 ticks
        if (player.tickCount % 4 == 0) {
            player.swing(InteractionHand.MAIN_HAND, true);
        }

        if (player.gameMode.getGameModeForPlayer() == GameType.CREATIVE) {
            boolean broken = player.gameMode.destroyBlock(pos);
            resetMining();
            return broken;
        }

        float delta = state.getDestroyProgress(player, level, pos);
        if (delta <= 0.0f) {
            delta = 0.01f;
        }
        miningProgress += delta;

        int stage = Math.min(9, (int) (miningProgress * 10.0f));
        if (stage != lastBreakStage) {
            level.destroyBlockProgress(player.getId(), pos, stage);
            lastBreakStage = stage;
        }

        if (miningProgress >= 1.0f) {
            level.destroyBlockProgress(player.getId(), pos, -1);
            boolean broken = player.gameMode.destroyBlock(pos);
            resetMining();
            return broken;
        }
        return false;
    }

    public void resetMining() {
        if (miningPos != null) {
            player.serverLevel().destroyBlockProgress(player.getId(), miningPos, -1);
            miningPos = null;
        }
        miningProgress = 0.0f;
        lastBreakStage = -1;
    }

    /**
     * Places a block from the player's inventory into {@code pos} if reachable and unobstructed.
     */
    public boolean placeBlockFromInventory(BlockPos pos, Item blockItem) {
        if (!(blockItem instanceof BlockItem bi)) {
            return false;
        }
        ServerLevel level = player.serverLevel();
        if (!level.getBlockState(pos).canBeReplaced()) {
            return false;
        }
        // Do not suffocate self inside the placed block
        AABB blockBox = new AABB(pos);
        if (player.getBoundingBox().intersects(blockBox)) {
            return false;
        }
        int slot = findInventorySlot(blockItem);
        if (slot < 0) {
            return false;
        }

        moveSlotToMainHand(slot);
        lookAt(pos);

        BlockState placementState = bi.getBlock().defaultBlockState();
        if (!placementState.canSurvive(level, pos)) {
            return false;
        }

        boolean placed = level.setBlock(pos, placementState, 3);
        if (placed) {
            player.swing(InteractionHand.MAIN_HAND, true);
            level.playSound(null, pos, placementState.getSoundType(level, pos, player).getPlaceSound(),
                    SoundSource.BLOCKS, 1.0f, 1.0f);
            if (!player.isCreative()) {
                player.getMainHandItem().shrink(1);
            }
        }
        return placed;
    }

    /**
     * Performs a melee attack respecting Minecraft's weapon attack cooldown and selecting the strongest weapon.
     */
    public boolean attackEntity(LivingEntity target) {
        if (target == null || !target.isAlive() || target.isRemoved()) {
            return false;
        }
        double distSq = player.distanceToSqr(target);
        if (distSq > 16.0) { // 4.0 blocks reach
            return false;
        }

        lookAt(target);
        equipBestWeapon();

        if (player.getAttackStrengthScale(0.5f) < 0.9f) {
            return false;
        }
        player.swing(InteractionHand.MAIN_HAND, true);
        player.attack(target);
        player.resetAttackStrengthTicker();
        return true;
    }

    /**
     * Begins eating the best available food item in inventory.
     *
     * @return {@code true} if eating started or is already in progress; {@code false} if no food is available.
     */
    public boolean startEatingBestFood() {
        if (isEating()) {
            return true;
        }
        int bestSlot = findBestFoodSlot();
        if (bestSlot < 0) {
            return false;
        }
        moveSlotToMainHand(bestSlot);
        eatingSlot = player.getInventory().selected;
        eatingTicksRemaining = 24;
        return true;
    }

    public boolean isEating() {
        return eatingTicksRemaining > 0;
    }

    public boolean hasEdibleFood() {
        return findBestFoodSlot() >= 0;
    }

    private void tickEating() {
        if (eatingTicksRemaining <= 0) {
            return;
        }
        ItemStack stack = player.getInventory().getItem(eatingSlot);
        if (stack.isEmpty() || !stack.isEdible()) {
            eatingTicksRemaining = 0;
            eatingSlot = -1;
            return;
        }
        if (eatingTicksRemaining % 6 == 0) {
            player.serverLevel().playSound(null, player.blockPosition(),
                    SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.8f, 1.0f);
        }
        eatingTicksRemaining--;
        if (eatingTicksRemaining == 0) {
            FoodProperties food = stack.getFoodProperties(player);
            if (food != null) {
                player.getFoodData().eat(stack.getItem(), stack, player);
                if (!player.isCreative()) {
                    stack.shrink(1);
                }
                player.serverLevel().playSound(null, player.blockPosition(),
                        SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.7f, 1.0f);
            }
            eatingSlot = -1;
        }
    }

    /**
     * Picks up nearby dropped {@link ItemEntity} entities within vanilla pickup radius.
     */
    private void pickupNearbyItems() {
        if (player.isSpectator() || player.isDeadOrDying()) {
            return;
        }
        AABB pickupBox = player.getBoundingBox().inflate(1.5, 0.75, 1.5);
        List<ItemEntity> drops = player.serverLevel().getEntitiesOfClass(
                ItemEntity.class,
                pickupBox,
                item -> !item.isRemoved() && !item.hasPickUpDelay() && !item.getItem().isEmpty()
        );
        for (ItemEntity itemEntity : drops) {
            ItemStack stack = itemEntity.getItem();
            int originalCount = stack.getCount();
            if (player.getInventory().add(stack)) {
                int picked = originalCount - stack.getCount();
                if (picked > 0) {
                    player.serverLevel().getChunkSource().broadcast(
                            player,
                            new ClientboundTakeItemEntityPacket(itemEntity.getId(), player.getId(), picked)
                    );
                    player.serverLevel().playSound(null, player.blockPosition(),
                            SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.25f, 1.4f);
                }
                if (stack.isEmpty()) {
                    itemEntity.discard();
                }
            }
        }
    }

    /** Equips the fastest valid mining tool for {@code state} into the active hotbar slot. */
    public void equipBestToolFor(BlockState state) {
        Inventory inv = player.getInventory();
        int bestSlot = inv.selected;
        float bestSpeed = getMiningSpeed(inv.getSelected(), state);

        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack candidate = inv.items.get(i);
            float speed = getMiningSpeed(candidate, state);
            if (speed > bestSpeed + 0.05f) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        if (bestSlot != inv.selected) {
            moveSlotToMainHand(bestSlot);
        }
    }

    private float getMiningSpeed(ItemStack stack, BlockState state) {
        if (stack.isEmpty()) {
            return 1.0f;
        }
        float speed = stack.getDestroySpeed(state);
        if (speed > 1.0f) {
            int eff = EnchantmentHelper.getBlockEfficiency(player);
            if (eff > 0) {
                speed += eff * eff + 1;
            }
        }
        if (stack.isCorrectToolForDrops(state)) {
            speed += 2.0f;
        }
        return speed;
    }

    /** Equips the highest attack-damage melee weapon from inventory. */
    public void equipBestWeapon() {
        Inventory inv = player.getInventory();
        int bestSlot = inv.selected;
        double bestDamage = getAttackDamage(inv.getSelected());

        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack candidate = inv.items.get(i);
            double dmg = getAttackDamage(candidate);
            if (dmg > bestDamage) {
                bestDamage = dmg;
                bestSlot = i;
            }
        }
        if (bestSlot != inv.selected) {
            moveSlotToMainHand(bestSlot);
        }
    }

    private double getAttackDamage(ItemStack stack) {
        if (stack.isEmpty()) {
            return 1.0;
        }
        double total = 1.0;
        var modifiers = stack.getAttributeModifiers(EquipmentSlot.MAINHAND)
                .get(Attributes.ATTACK_DAMAGE);
        for (var mod : modifiers) {
            total += mod.getAmount();
        }
        if (stack.getItem() instanceof TieredItem) {
            total += 0.25;
        }
        return total;
    }

    public int findBestFoodSlot() {
        Inventory inv = player.getInventory();
        int bestSlot = -1;
        float bestScore = -1.0f;
        for (int i = 0; i < inv.items.size(); i++) {
            ItemStack stack = inv.items.get(i);
            if (stack.isEmpty() || !stack.isEdible()) {
                continue;
            }
            FoodProperties food = stack.getFoodProperties(player);
            if (food == null) {
                continue;
            }
            // Avoid rotten flesh or spider eyes unless starving
            float score = food.getNutrition() + food.getSaturationModifier() * 6.0f;
            if (!food.getEffects().isEmpty()) {
                score *= 0.25f;
            }
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    public int findInventorySlot(Item item) {
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.items.size(); i++) {
            if (inv.items.get(i).is(item)) {
                return i;
            }
        }
        return -1;
    }

    /** Ensures the item at {@code slot} is held in the active main-hand hotbar slot. */
    public void moveSlotToMainHand(int slot) {
        Inventory inv = player.getInventory();
        if (slot < 0 || slot >= inv.items.size()) {
            return;
        }
        if (slot < 9) {
            inv.selected = slot;
        } else {
            int targetHotbar = inv.selected;
            ItemStack handStack = inv.items.get(targetHotbar);
            inv.items.set(targetHotbar, inv.items.get(slot));
            inv.items.set(slot, handStack);
        }
    }

    /** Finds a clear adjacent position around {@code center} suitable for placing a utility block. */
    public BlockPos findNearbyPlaceableSpot(BlockPos center) {
        ServerLevel level = player.serverLevel();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos candidate = center.relative(dir);
            if (level.getBlockState(candidate).canBeReplaced()
                    && level.getBlockState(candidate.below()).isFaceSturdy(level, candidate.below(), Direction.UP)
                    && !player.getBoundingBox().intersects(new AABB(candidate))) {
                return candidate;
            }
        }
        return null;
    }
}
