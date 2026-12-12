package ink.glowing.itemize.paper.item;

import ink.glowing.itemize.Itemize;
import ink.glowing.utils.num.NumberUtils;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;

import java.util.Locale;
import java.util.OptionalInt;

public class MaterialItemResolver extends ItemResolver {
    public MaterialItemResolver() {
        super(Itemize.itemizeKey("material"));
    }

    @Override
    public @Nullable ItemStack resolve(@NotNull String params) {
        String[] split = params.split(" ", 2);
        Material material = Material.getMaterial(split[0].toUpperCase(Locale.ROOT));
        if (material == null || !material.isItem()) return null;

        if (split.length == 1) {
            return ItemStack.of(material);
        } else {
            OptionalInt amountOpt = NumberUtils.parseInt(split[1]);
            if (amountOpt.isEmpty()) return null;
            int amount = amountOpt.getAsInt();
            return amount <= 0
                    ? null
                    : ItemStack.of(material, amount);
        }
    }
}
