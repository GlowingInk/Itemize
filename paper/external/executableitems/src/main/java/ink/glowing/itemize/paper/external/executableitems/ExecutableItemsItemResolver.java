package ink.glowing.itemize.paper.external.executableitems;

import com.ssomar.score.api.executableitems.ExecutableItemsAPI;
import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.Resolver;
import ink.glowing.itemize.paper.item.ItemResolver;
import ink.glowing.utils.num.NumberUtils;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

public final class ExecutableItemsItemResolver extends ItemResolver implements Resolver.WithKeys {
    public ExecutableItemsItemResolver() {
        super(Itemize.itemizeKey("executableitems"));
    }

    @Override
    public @NotNull Collection<String> keys() {
        if (!ExecutableItemsAPI.isEnabled()) return List.of();
        var manager = ExecutableItemsAPI.getExecutableItemsManager();
        return manager.isLoaded() ? manager.getExecutableItemIdsList() : List.of();
    }

    @Override
    public @Nullable ItemStack resolve(@NotNull String params) {
        if (params.isEmpty() || !ExecutableItemsAPI.isEnabled()) return null;
        String[] split = params.split(" ", -1);
        if (split.length > 3 || split[0].isEmpty()) return null;

        int amount;
        Optional<Integer> usage;
        if (split.length >= 2) {
            OptionalInt amountOpt = NumberUtils.parseInt(split[1]);
            if (amountOpt.isEmpty()) return null;
            amount = amountOpt.getAsInt();
            if (amount <= 0) return null;

            if (split.length == 3) {
                OptionalInt usageOpt = NumberUtils.parseInt(split[2]);
                if (usageOpt.isEmpty()) return null;
                int usageVal = usageOpt.getAsInt();
                if (usageVal < -1) return null;
                usage = Optional.of(usageVal);
            } else {
                usage = Optional.empty();
            }
        } else {
            amount = 1;
            usage = Optional.empty();
        }

        return ExecutableItemsAPI.getExecutableItemsManager()
                .getExecutableItem(split[0])
                .map(item -> item.buildItem(amount, usage, Optional.empty()))
                .orElse(null);
    }
}
