package dev.synapseplayer.skills;

import dev.synapseplayer.entity.SynapseServerPlayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Queries Minecraft's live {@link net.minecraft.world.item.crafting.RecipeManager} to craft items accurately
 * using genuine inventory ingredients and 2x2 vs 3x3 crafting table rules.
 */
public final class RecipeCraftingService {

    public record CraftOutcome(boolean success, boolean needsCraftingTable, int craftedCount, String message) {
    }

    private RecipeCraftingService() {
    }

    /**
     * Attempts to craft {@code targetItemQuery} up to {@code requestedCount} total items.
     */
    public static CraftOutcome tryCraft(
            SynapseServerPlayer player,
            String targetItemQuery,
            int requestedCount,
            boolean hasNearbyCraftingTable
    ) {
        if (targetItemQuery == null || targetItemQuery.isBlank()) {
            return new CraftOutcome(false, false, 0, "No target item specified for crafting.");
        }

        String normalized = normalizeId(targetItemQuery);
        RegistryAccess registryAccess = player.serverLevel().registryAccess();
        List<CraftingRecipe> allRecipes = player.getServer().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING);

        List<CraftingRecipe> matchingRecipes = new ArrayList<>();
        for (CraftingRecipe recipe : allRecipes) {
            ItemStack output = recipe.getResultItem(registryAccess);
            if (output.isEmpty()) continue;
            String outPath = BuiltInRegistries.ITEM.getKey(output.getItem()).getPath();
            if (matchesQuery(outPath, normalized)) {
                matchingRecipes.add(recipe);
            }
        }

        if (matchingRecipes.isEmpty()) {
            return new CraftOutcome(false, false, 0,
                    "No crafting recipe exists for '" + normalized + "'.");
        }

        // Prefer recipes that can currently be crafted with existing inventory
        boolean anyNeededTable = false;
        CraftingRecipe firstMissingRecipe = null;

        for (CraftingRecipe recipe : matchingRecipes) {
            boolean fitsInHand = recipe.canCraftInDimensions(2, 2);
            if (!fitsInHand && !hasNearbyCraftingTable) {
                anyNeededTable = true;
                continue;
            }
            if (canAffordRecipe(player.getInventory(), recipe)) {
                int produced = executeRecipeCrafts(player, recipe, registryAccess, Math.max(1, requestedCount));
                if (produced > 0) {
                    String outName = BuiltInRegistries.ITEM.getKey(recipe.getResultItem(registryAccess).getItem()).getPath();
                    return new CraftOutcome(true, false, produced,
                            "Crafted " + produced + "x " + outName + ".");
                }
            } else if (firstMissingRecipe == null) {
                firstMissingRecipe = recipe;
            }
        }

        if (anyNeededTable && firstMissingRecipe == null) {
            return new CraftOutcome(false, true, 0,
                    "Crafting '" + normalized + "' requires a crafting_table nearby.");
        }

        // Summarize what ingredients are needed so the AI brain can gather them next
        String ingredientHint = firstMissingRecipe != null
                ? describeRecipeIngredients(firstMissingRecipe)
                : describeRecipeIngredients(matchingRecipes.get(0));
        return new CraftOutcome(false, false, 0,
                "Missing ingredients to craft " + normalized + " (needs: " + ingredientHint + ").");
    }

    /** Checks if any recipe matching {@code targetItemQuery} requires a 3x3 crafting table. */
    public static boolean requiresCraftingTable(SynapseServerPlayer player, String targetItemQuery) {
        String normalized = normalizeId(targetItemQuery);
        RegistryAccess registryAccess = player.serverLevel().registryAccess();
        boolean foundAny = false;
        for (CraftingRecipe recipe : player.getServer().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            ItemStack output = recipe.getResultItem(registryAccess);
            if (output.isEmpty()) continue;
            String outPath = BuiltInRegistries.ITEM.getKey(output.getItem()).getPath();
            if (matchesQuery(outPath, normalized)) {
                foundAny = true;
                if (recipe.canCraftInDimensions(2, 2)) {
                    return false;
                }
            }
        }
        return foundAny;
    }

    private static boolean canAffordRecipe(Inventory inv, CraftingRecipe recipe) {
        int[] virtualCounts = new int[inv.items.size()];
        for (int i = 0; i < inv.items.size(); i++) {
            virtualCounts[i] = inv.items.get(i).getCount();
        }
        for (Ingredient ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) continue;
            boolean matched = false;
            for (int i = 0; i < inv.items.size(); i++) {
                if (virtualCounts[i] > 0 && ingredient.test(inv.items.get(i))) {
                    virtualCounts[i]--;
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        return true;
    }

    private static int executeRecipeCrafts(
            SynapseServerPlayer player,
            CraftingRecipe recipe,
            RegistryAccess registryAccess,
            int desiredItemCount
    ) {
        Inventory inv = player.getInventory();
        int totalProduced = 0;
        int safetyMaxBatches = 32;

        while (totalProduced < desiredItemCount && safetyMaxBatches-- > 0) {
            if (!canAffordRecipe(inv, recipe)) {
                break;
            }
            // Consume real ingredients
            for (Ingredient ingredient : recipe.getIngredients()) {
                if (ingredient.isEmpty()) continue;
                for (int i = 0; i < inv.items.size(); i++) {
                    ItemStack stack = inv.items.get(i);
                    if (!stack.isEmpty() && ingredient.test(stack)) {
                        stack.shrink(1);
                        break;
                    }
                }
            }

            ItemStack result = recipe.getResultItem(registryAccess).copy();
            totalProduced += result.getCount();
            if (!inv.add(result) && !result.isEmpty()) {
                player.drop(result, false);
            }
        }
        return totalProduced;
    }

    private static String describeRecipeIngredients(CraftingRecipe recipe) {
        StringBuilder sb = new StringBuilder();
        int shown = 0;
        for (Ingredient ing : recipe.getIngredients()) {
            if (ing.isEmpty()) continue;
            ItemStack[] stacks = ing.getItems();
            if (stacks.length > 0) {
                if (shown > 0) sb.append(", ");
                sb.append(BuiltInRegistries.ITEM.getKey(stacks[0].getItem()).getPath());
                shown++;
                if (shown >= 6) {
                    sb.append(", ...");
                    break;
                }
            }
        }
        return sb.length() == 0 ? "unknown" : sb.toString();
    }

    private static boolean matchesQuery(String itemPath, String query) {
        if (itemPath.equals(query)) {
            return true;
        }
        // Smart category match for common generic LLM requests like "planks", "bed", "boat"
        return switch (query) {
            case "planks", "wood_planks" -> itemPath.endsWith("_planks");
            case "bed" -> itemPath.endsWith("_bed");
            case "boat" -> itemPath.endsWith("_boat");
            case "door" -> itemPath.endsWith("_door");
            default -> false;
        };
    }

    public static Item resolveItem(String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return Items.AIR;
        }
        String clean = normalizeId(rawId);
        ResourceLocation id = clean.contains(":") ? ResourceLocation.tryParse(clean) : ResourceLocation.tryBuild("minecraft", clean);
        if (id == null) {
            return Items.AIR;
        }
        return BuiltInRegistries.ITEM.get(id);
    }

    public static String normalizeId(String raw) {
        String s = raw.trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (s.startsWith("minecraft:")) {
            s = s.substring("minecraft:".length());
        }
        return s;
    }
}
