package dev.synapseplayer.entity;

import net.minecraft.block.BlockState;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.FoodComponent;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ToolItem;
import net.minecraft.network.packet.s2c.play.ItemPickupAnimationS2CPacket;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameMode;

import java.util.List;

/**
 * Embodied server-side physics and motor controller for {@link SynapseServerPlayer}.
 * <p>
 * Because vanilla {@code ServerPlayerEntity} normally relies on client-side physics packets,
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
    private Vec3d moveTarget = null;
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
        this.player.setStepHeight(0.6f);
    }

    /** Schedules movement toward a world-space point for the current tick. */
    public void steerToward(Vec3d target, boolean sprint) {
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
    public void lookAt(Vec3d target) {
        this.lockedLookThisTick = true;
        Vec3d eyes = player.getEyePos();
        double dx = target.x - eyes.x;
        double dy = target.y - eyes.y;
        double dz = target.z - eyes.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) -(MathHelper.atan2(dy, horiz) * (180.0 / Math.PI));
        pitch = MathHelper.clamp(pitch, -89.0f, 89.0f);

        player.setYaw(yaw);
        player.setPitch(pitch);
        player.setHeadYaw(yaw);
        player.setBodyYaw(yaw);
    }

    public void lookAt(BlockPos pos) {
        lookAt(Vec3d.ofCenter(pos));
    }

    public void lookAt(Entity entity) {
        lookAt(entity.getEyePos());
    }

    /**
     * Advances 1 tick of server-side player physics, item pickup, and eating progression.
     */
    public void tickPhysics() {
        if (player.isDead() || player.isRemoved()) {
            return;
        }
        if (jumpCooldownTicks > 0) {
            jumpCooldownTicks--;
        }

        // Advance active eating action if underway
        tickEating();

        // Pull nearby dropped items into inventory like a genuine player
        pickupNearbyItems();

        Vec3d vel = player.getVelocity();
        double vx = vel.x;
        double vy = vel.y;
        double vz = vel.z;

        boolean inWater = player.isTouchingWater();
        boolean inLava = player.isInLava();

        if (moveTarget != null) {
            double dx = moveTarget.x - player.getX();
            double dy = moveTarget.y - player.getY();
            double dz = moveTarget.z - player.getZ();
            double horizDist = Math.sqrt(dx * dx + dz * dz);

            if (horizDist > 0.08) {
                double speed = inWater ? WATER_SPEED : (wantsSprint && player.getHungerManager().getFoodLevel() > 6 ? SPRINT_SPEED : WALK_SPEED);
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
                    float yaw = (float) (MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
                    player.setYaw(yaw);
                    player.setHeadYaw(yaw);
                    player.setBodyYaw(yaw);
                }

                // Auto-jump if destination is higher or we collided horizontally into a 1-block ledge
                if ((dy > 0.45 || player.horizontalCollision) && player.isOnGround() && jumpCooldownTicks == 0) {
                    wantsJump = true;
                }
                if (inWater && dy > 0.15) {
                    wantsSwimUp = true;
                }

                player.setSprinting(wantsSprint && !inWater && !isEating() && player.getHungerManager().getFoodLevel() > 6);
                player.addExhaustion(wantsSprint ? 0.008f : 0.0015f);
            } else {
                vx *= 0.5;
                vz *= 0.5;
                player.setSprinting(false);
            }
        } else {
            double drag = player.isOnGround() ? 0.55 : 0.91;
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
            if (wantsJump && player.isOnGround() && jumpCooldownTicks == 0) {
                vy = JUMP_VELOCITY;
                jumpCooldownTicks = 6;
                player.addExhaustion(0.05f);
            } else {
                vy = (vy - GRAVITY) * 0.98;
            }
        }

        double prevY = player.getY();
        player.setVelocity(vx, vy, vz);
        player.move(MovementType.SELF, player.getVelocity());

        // Apply accurate fall damage on landing
        double dyMoved = player.getY() - prevY;
        if (player.isOnGround()) {
            if (player.fallDistance > 3.0f && !inWater) {
                player.handleFallDamage(player.fallDistance, 1.0f, player.getDamageSources().fall());
            }
            player.fallDistance = 0.0f;
            if (player.getVelocity().y < 0) {
                player.setVelocity(player.getVelocity().x, 0.0, player.getVelocity().z);
            }
        } else if (dyMoved < 0 && !inWater) {
            player.fallDistance += (float) (-dyMoved);
        } else if (inWater) {
            player.fallDistance = 0.0f;
        }

        // Update limb swing animation for nearby players observing the AI
        player.updateLimbs(false);

        // Reset per-tick locomotion intents
        clearMovement();
    }

    /**
     * Mines a block incrementally using real Minecraft tool hardness/speed formulas.
     *
     * @return {@code true} once the block breaks (or is already air).
     */
    public boolean mineBlockTick(BlockPos pos) {
        ServerWorld world = player.getServerWorld();
        BlockState state = world.getBlockState(pos);
        if (state.isAir() || state.getHardness(world, pos) < 0) {
            resetMining();
            return state.isAir();
        }

        lookAt(pos);
        equipBestToolFor(state);

        if (!pos.equals(miningPos)) {
            resetMining();
            miningPos = pos.toImmutable();
            miningProgress = 0.0f;
            lastBreakStage = -1;
        }

        // Swing arm visually every 4 ticks
        if (player.age % 4 == 0) {
            player.swingHand(Hand.MAIN_HAND, true);
        }

        if (player.interactionManager.getGameMode() == GameMode.CREATIVE) {
            boolean broken = player.interactionManager.tryBreakBlock(pos);
            resetMining();
            return broken;
        }

        float delta = state.calcBlockBreakingDelta(player, world, pos);
        if (delta <= 0.0f) {
            delta = 0.01f;
        }
        miningProgress += delta;

        int stage = Math.min(9, (int) (miningProgress * 10.0f));
        if (stage != lastBreakStage) {
            world.setBlockBreakingInfo(player.getId(), pos, stage);
            lastBreakStage = stage;
        }

        if (miningProgress >= 1.0f) {
            world.setBlockBreakingInfo(player.getId(), pos, -1);
            boolean broken = player.interactionManager.tryBreakBlock(pos);
            resetMining();
            return broken;
        }
        return false;
    }

    public void resetMining() {
        if (miningPos != null) {
            player.getServerWorld().setBlockBreakingInfo(player.getId(), miningPos, -1);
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
        ServerWorld world = player.getServerWorld();
        if (!world.getBlockState(pos).isReplaceable()) {
            return false;
        }
        // Do not suffocate self inside the placed block
        Box blockBox = new Box(pos);
        if (player.getBoundingBox().intersects(blockBox)) {
            return false;
        }
        int slot = findInventorySlot(blockItem);
        if (slot < 0) {
            return false;
        }

        moveSlotToMainHand(slot);
        lookAt(pos);

        BlockState placementState = bi.getBlock().getDefaultState();
        if (!placementState.canPlaceAt(world, pos)) {
            return false;
        }

        boolean placed = world.setBlockState(pos, placementState, 3);
        if (placed) {
            player.swingHand(Hand.MAIN_HAND, true);
            world.playSound(null, pos, placementState.getSoundGroup().getPlaceSound(),
                    SoundCategory.BLOCKS, 1.0f, 1.0f);
            if (!player.isCreative()) {
                player.getMainHandStack().decrement(1);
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
        double distSq = player.squaredDistanceTo(target);
        if (distSq > 16.0) { // 4.0 blocks reach
            return false;
        }

        lookAt(target);
        equipBestWeapon();

        if (player.getAttackCooldownProgress(0.5f) < 0.9f) {
            return false;
        }
        player.swingHand(Hand.MAIN_HAND, true);
        player.attack(target);
        player.resetLastAttackedTicks();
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
        eatingSlot = player.getInventory().selectedSlot;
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
        ItemStack stack = player.getInventory().getStack(eatingSlot);
        if (stack.isEmpty() || !stack.isFood()) {
            eatingTicksRemaining = 0;
            eatingSlot = -1;
            return;
        }
        if (eatingTicksRemaining % 6 == 0) {
            player.getServerWorld().playSound(null, player.getBlockPos(),
                    SoundEvents.ENTITY_GENERIC_EAT, SoundCategory.PLAYERS, 0.8f, 1.0f);
        }
        eatingTicksRemaining--;
        if (eatingTicksRemaining == 0) {
            FoodComponent food = stack.getItem().getFoodComponent();
            if (food != null) {
                player.getHungerManager().eat(stack.getItem(), stack);
                if (!player.isCreative()) {
                    stack.decrement(1);
                }
                player.getServerWorld().playSound(null, player.getBlockPos(),
                        SoundEvents.ENTITY_PLAYER_BURP, SoundCategory.PLAYERS, 0.7f, 1.0f);
            }
            eatingSlot = -1;
        }
    }

    /**
     * Picks up nearby dropped {@link ItemEntity} entities within vanilla pickup radius.
     */
    private void pickupNearbyItems() {
        if (player.isSpectator() || player.isDead()) {
            return;
        }
        Box pickupBox = player.getBoundingBox().expand(1.5, 0.75, 1.5);
        List<ItemEntity> drops = player.getServerWorld().getEntitiesByClass(
                ItemEntity.class,
                pickupBox,
                item -> !item.isRemoved() && !item.cannotPickup() && !item.getStack().isEmpty()
        );
        for (ItemEntity itemEntity : drops) {
            ItemStack stack = itemEntity.getStack();
            int originalCount = stack.getCount();
            if (player.getInventory().insertStack(stack)) {
                int picked = originalCount - stack.getCount();
                if (picked > 0) {
                    player.getServerWorld().getChunkManager().sendToOtherNearbyPlayers(
                            player,
                            new ItemPickupAnimationS2CPacket(itemEntity.getId(), player.getId(), picked)
                    );
                    player.getServerWorld().playSound(null, player.getBlockPos(),
                            SoundEvents.ENTITY_ITEM_PICKUP, SoundCategory.PLAYERS, 0.25f, 1.4f);
                }
                if (stack.isEmpty()) {
                    itemEntity.discard();
                }
            }
        }
    }

    /** Equips the fastest valid mining tool for {@code state} into the active hotbar slot. */
    public void equipBestToolFor(BlockState state) {
        PlayerInventory inv = player.getInventory();
        int bestSlot = inv.selectedSlot;
        float bestSpeed = getMiningSpeed(inv.getMainHandStack(), state);

        for (int i = 0; i < inv.main.size(); i++) {
            ItemStack candidate = inv.main.get(i);
            float speed = getMiningSpeed(candidate, state);
            if (speed > bestSpeed + 0.05f) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        if (bestSlot != inv.selectedSlot) {
            moveSlotToMainHand(bestSlot);
        }
    }

    private float getMiningSpeed(ItemStack stack, BlockState state) {
        if (stack.isEmpty()) {
            return 1.0f;
        }
        float speed = stack.getMiningSpeedMultiplier(state);
        if (speed > 1.0f) {
            int eff = EnchantmentHelper.getEfficiency(player);
            if (eff > 0) {
                speed += eff * eff + 1;
            }
        }
        if (stack.isSuitableFor(state)) {
            speed += 2.0f;
        }
        return speed;
    }

    /** Equips the highest attack-damage melee weapon from inventory. */
    public void equipBestWeapon() {
        PlayerInventory inv = player.getInventory();
        int bestSlot = inv.selectedSlot;
        double bestDamage = getAttackDamage(inv.getMainHandStack());

        for (int i = 0; i < inv.main.size(); i++) {
            ItemStack candidate = inv.main.get(i);
            double dmg = getAttackDamage(candidate);
            if (dmg > bestDamage) {
                bestDamage = dmg;
                bestSlot = i;
            }
        }
        if (bestSlot != inv.selectedSlot) {
            moveSlotToMainHand(bestSlot);
        }
    }

    private double getAttackDamage(ItemStack stack) {
        if (stack.isEmpty()) {
            return 1.0;
        }
        double total = 1.0;
        var modifiers = stack.getAttributeModifiers(EquipmentSlot.MAINHAND)
                .get(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        for (var mod : modifiers) {
            total += mod.getValue();
        }
        if (stack.getItem() instanceof ToolItem) {
            total += 0.25;
        }
        return total;
    }

    public int findBestFoodSlot() {
        PlayerInventory inv = player.getInventory();
        int bestSlot = -1;
        float bestScore = -1.0f;
        for (int i = 0; i < inv.main.size(); i++) {
            ItemStack stack = inv.main.get(i);
            if (stack.isEmpty() || !stack.isFood()) {
                continue;
            }
            FoodComponent food = stack.getItem().getFoodComponent();
            if (food == null) {
                continue;
            }
            // Avoid rotten flesh or spider eyes unless starving
            float score = food.getHunger() + food.getSaturationModifier() * 6.0f;
            if (!food.getStatusEffects().isEmpty()) {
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
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.main.size(); i++) {
            if (inv.main.get(i).isOf(item)) {
                return i;
            }
        }
        return -1;
    }

    /** Ensures the item at {@code slot} is held in the active main-hand hotbar slot. */
    public void moveSlotToMainHand(int slot) {
        PlayerInventory inv = player.getInventory();
        if (slot < 0 || slot >= inv.main.size()) {
            return;
        }
        if (slot < 9) {
            inv.selectedSlot = slot;
        } else {
            int targetHotbar = inv.selectedSlot;
            ItemStack handStack = inv.main.get(targetHotbar);
            inv.main.set(targetHotbar, inv.main.get(slot));
            inv.main.set(slot, handStack);
        }
    }

    /** Finds a clear adjacent position around {@code center} suitable for placing a utility block. */
    public BlockPos findNearbyPlaceableSpot(BlockPos center) {
        ServerWorld world = player.getServerWorld();
        for (Direction dir : Direction.Type.HORIZONTAL) {
            BlockPos candidate = center.offset(dir);
            if (world.getBlockState(candidate).isReplaceable()
                    && world.getBlockState(candidate.down()).isSolidBlock(world, candidate.down())
                    && !player.getBoundingBox().intersects(new Box(candidate))) {
                return candidate;
            }
        }
        return null;
    }
}
