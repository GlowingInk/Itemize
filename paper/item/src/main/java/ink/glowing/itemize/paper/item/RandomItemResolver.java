package ink.glowing.itemize.paper.item;

import ink.glowing.itemize.Itemize;
import ink.glowing.utils.rng.weight.WeightedPicker;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

public class RandomItemResolver extends ItemResolver { // TODO
    private WeightedPicker<Supplier<ItemStack>> weightedPicker;

    protected RandomItemResolver() {
        super(Itemize.itemizeKey("random"));
    }

    @Override
    public @Nullable ItemStack resolve(@NotNull String params) {
        return null;
    }
}
