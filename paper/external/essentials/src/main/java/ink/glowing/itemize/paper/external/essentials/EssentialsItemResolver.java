package ink.glowing.itemize.paper.external.essentials;

import com.earth2me.essentials.CommandSource;
import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.MetaItemStack;
import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.Resolver;
import ink.glowing.itemize.ResolvingChief;
import ink.glowing.itemize.paper.item.ItemResolver;
import ink.glowing.utils.num.NumberUtils;
import net.ess3.api.IItemDb;
import org.bukkit.Server;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public final class EssentialsItemResolver extends ItemResolver implements Resolver.WithKeys {
    private final Essentials ess;
    private final IItemDb itemDb;
    private final CommandSource console;
    private volatile List<String> keys;

    public EssentialsItemResolver(@NotNull Server server) {
        super(Itemize.itemizeKey("essentials"));
        this.ess = (Essentials) Objects.requireNonNull(server.getPluginManager().getPlugin("Essentials"));
        this.itemDb = ess.getItemDb();
        this.console = new CommandSource(ess, server.getConsoleSender());
        this.keys = collectKeys();
    }

    @Override
    public void reload(@NotNull ResolvingChief<ItemStack> chief) {
        this.keys = collectKeys();
    }

    @Override
    public @NotNull List<String> keys() {
        return keys;
    }

    private List<String> collectKeys() {
        return itemDb.isReady() ? List.copyOf(itemDb.listNames()) : List.of();
    }

    @Override
    public @Nullable ItemStack resolve(@NotNull String params) {
        try {
            if (params.isEmpty()) return null;
            String[] split = params.split(" ", -1);
            ItemStack item = itemDb.get(split[0]);
            if (item == null) {
                return null;
            }

            if (split.length == 1) {
                if (item.getType().isAir()) return item;
                int defAmount = ess.getSettings().getDefaultStackSize();
                if (defAmount > 0) item.setAmount(defAmount);
                return item;
            }

            int amount = NumberUtils.parseInt(split[1], -1);
            if (amount <= 0) return null;
            if (item.getType().isAir()) {
                return split.length == 2 ? item : null;
            }
            item.setAmount(amount);

            if (split.length == 2) {
                return item;
            }

            MetaItemStack essItem = new MetaItemStack(item);
            essItem.parseStringMeta(console, true, split, 2, ess);
            return essItem.getItemStack();
        } catch (Exception e) {
            return null;
        }
    }
}
