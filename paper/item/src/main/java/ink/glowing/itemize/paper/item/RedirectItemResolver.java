package ink.glowing.itemize.paper.item;

import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.Resolver;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;

import java.util.function.Supplier;

public class RedirectItemResolver extends ConfigItemResolver<RedirectItemResolver.RedirectedItem> {
    public RedirectItemResolver(@NotNull Itemize itemize) {
        super(Itemize.itemizeKey("redirect"), itemize, "item-redirects.yml", RedirectedItem.class);
    }

    @Override
    protected boolean validateEntry(@NotNull String alias, @NotNull RedirectedItem entry) {
        if (entry.value() == null || entry.value().isBlank()) {
            warn("Couldn't load '" + alias + "' redirecting entry, skipping it");
            return false;
        }
        return true;
    }

    @Override
    protected @Nullable Supplier<@Nullable ItemStack> buildSupplier(
            @NotNull String alias,
            @NotNull RedirectedItem entry,
            @NotNull TargetResolver targets
    ) {
        String value = entry.value();
        if (value == null) return null;
        Supplier<ItemStack> target = targets.resolve(value);
        if (target == null || target == Resolver.EMPTY_SUPPLIER) {
            warn("Couldn't resolve target '" + value + "' for '" + alias + "', skipping it");
            return null;
        }
        return wrapAmount(target, entry.overrideAmount(), alias);
    }

    @ConfigSerializable
    protected record RedirectedItem(@Nullable String value, @Nullable String overrideAmount) { }
}
