package ink.glowing.itemize.paper.item;

import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.Resolver;
import ink.glowing.itemize.ResolvingChief;
import ink.glowing.utils.rng.RngUtils;
import net.kyori.adventure.key.Key;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static ink.glowing.itemize.Resolver.emptySupplier;

public abstract class ConfigItemResolver<E> extends ItemResolver {
    protected final Itemize itemize;
    private final String cfgFile;
    private final Class<E> entryClass;
    private final YamlConfigurationLoader cfgLoader;
    private volatile Map<String, @NotNull Supplier<@Nullable ItemStack>> entries = Map.of();

    protected ConfigItemResolver(
            @NotNull Key key,
            @NotNull Itemize itemize,
            @NotNull String cfgFile,
            @NotNull Class<E> entryClass
    ) {
        super(key);
        this.itemize = itemize;
        this.cfgFile = cfgFile;
        this.entryClass = entryClass;
        this.cfgLoader = YamlConfigurationLoader.builder()
                .path(new File(itemize.getPlatform().getDataFolder(), cfgFile).toPath())
                .build();
    }

    @Override
    public void reload(@NotNull ResolvingChief<ItemStack> chief) throws ConfigurateException {
        try {
            itemize.getPlatform().prepareFile(cfgFile, true);
        } catch (IOException ex) {
            throw new ConfigurateException(ex);
        }
        entries = new EntryLoader(chief, readEntries(cfgLoader.load())).loadAll();
    }

    private Map<String, E> readEntries(ConfigurationNode cfg) throws ConfigurateException {
        Map<String, E> parsed = new LinkedHashMap<>();
        for (var entry : cfg.childrenMap().entrySet()) {
            String name = String.valueOf(entry.getKey());
            E value = entry.getValue().get(entryClass);
            if (value == null) {
                warn("Couldn't load '" + name + "' entry from " + cfgFile + ", skipping it");
                continue;
            }
            if (validateEntry(name, value)) {
                parsed.put(name, value);
            }
        }
        return parsed;
    }

    protected boolean validateEntry(@NotNull String name, @NotNull E entry) {
        return true;
    }

    protected abstract @Nullable Supplier<@Nullable ItemStack> buildSupplier(
            @NotNull String name,
            @NotNull E entry,
            @NotNull TargetResolver targets
    );

    @Override
    public @Nullable ItemStack resolve(@NotNull String params) {
        return asSuppler(params).get();
    }

    @Override
    public @NotNull Supplier<@Nullable ItemStack> asSuppler(@NotNull String params) {
        return entries.getOrDefault(params, emptySupplier());
    }

    protected @Nullable Supplier<@Nullable ItemStack> wrapAmount(
            @NotNull Supplier<@Nullable ItemStack> supplier,
            @Nullable String rawAmount,
            @NotNull String entryName
    ) {
        if (rawAmount == null) return supplier;
        IntSupplier amountSupplier = parseAmount(rawAmount, entryName);
        if (amountSupplier == null) return null;
        return () -> {
            ItemStack got = supplier.get();
            if (got != null && !got.isEmpty()) got.setAmount(amountSupplier.getAsInt());
            return got;
        };
    }

    private @Nullable IntSupplier parseAmount(String rawAmount, String entryName) {
        String trimmed = rawAmount.trim();
        int dashIndex = trimmed.indexOf('-');
        int min;
        int max;
        try {
            if (dashIndex < 0) {
                min = Integer.parseInt(trimmed);
                max = min;
            } else {
                min = Integer.parseInt(trimmed, 0, dashIndex, 10);
                max = Integer.parseInt(trimmed, dashIndex + 1, trimmed.length(), 10);
            }
        } catch (NumberFormatException ex) {
            warn("Invalid override-amount '" + rawAmount + "' for '" + entryName + "', skipping");
            return null;
        }
        if (min <= 0 || max < min) {
            warn("Invalid override-amount '" + rawAmount + "' for '" + entryName + "', skipping");
            return null;
        }
        return min == max
                ? () -> min
                : () -> (int) RngUtils.threadRandom().nextLong(min, (long) max + 1);
    }

    protected void warn(@NotNull String message) {
        itemize.getLogger().warning(message);
    }

    @FunctionalInterface
    protected interface TargetResolver {
        @Nullable Supplier<@Nullable ItemStack> resolve(@NotNull String value);
    }

    private final class EntryLoader {
        private final ResolvingChief<ItemStack> chief;
        private final Map<String, E> rawEntries;
        private final Map<String, Supplier<ItemStack>> resolved;
        private final Set<String> visiting = new HashSet<>();
        private final Set<String> failed = new HashSet<>();

        private EntryLoader(ResolvingChief<ItemStack> chief, Map<String, E> rawEntries) {
            this.chief = chief;
            this.rawEntries = rawEntries;
            this.resolved = new HashMap<>(rawEntries.size());
        }

        private Map<String, Supplier<ItemStack>> loadAll() {
            for (String name : rawEntries.keySet()) {
                resolveEntry(name);
            }
            return Map.copyOf(resolved);
        }

        private @Nullable Supplier<@Nullable ItemStack> resolveEntry(String name) {
            Supplier<ItemStack> existing = resolved.get(name);
            if (existing != null) return existing;
            if (failed.contains(name)) return null;

            E entry = rawEntries.get(name);
            if (entry == null) return null;

            if (!visiting.add(name)) {
                warn("Cyclic entry detected involving '" + name + "' in " + cfgFile + ", skipping it");
                failed.add(name);
                return null;
            }

            Supplier<ItemStack> built;
            try {
                built = buildSupplier(name, entry, this::resolveTarget);
            } finally {
                visiting.remove(name);
            }

            if (built == null || built == Resolver.EMPTY_SUPPLIER) {
                failed.add(name);
                return null;
            }
            resolved.put(name, built);
            return built;
        }

        private @Nullable Supplier<@Nullable ItemStack> resolveTarget(String value) {
            String[] split = value.split(" ", 2);
            if (chief.getResolver(split[0]) == ConfigItemResolver.this) {
                return resolveEntry(split.length > 1 ? split[1] : "");
            }
            return chief.resolvingSupplier(value);
        }
    }
}
