package ink.glowing.itemize.paper.item;

import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.Resolver;
import ink.glowing.itemize.ResolvingChief;
import ink.glowing.utils.rng.RngUtils;
import ink.glowing.utils.rng.weight.WeightedPicker;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import static ink.glowing.itemize.Resolver.emptySupplier;

public class GroupItemResolver extends ItemResolver implements Resolver.WithKeys {
    private static final String CFG_FILE = "item-groups.yml";

    private final Itemize itemize;
    private final YamlConfigurationLoader cfgLoader;
    private volatile Map<String, @NotNull Supplier<@Nullable ItemStack>> entries = Map.of();

    public GroupItemResolver(@NotNull Itemize itemize) {
        super(Itemize.itemizeKey("group"));
        this.itemize = itemize;
        this.cfgLoader = YamlConfigurationLoader.builder()
                .path(new File(itemize.getPlatform().getDataFolder(), CFG_FILE).toPath())
                .build();
    }

    @Override
    public void reload(@NotNull ResolvingChief<ItemStack> chief) throws ConfigurateException {
        try {
            itemize.getPlatform().prepareFile(CFG_FILE, true);
        } catch (IOException ex) {
            throw new ConfigurateException(ex);
        }
        entries = new EntryLoader(chief, readEntries(cfgLoader.load())).loadAll();
    }

    @Override
    public @NotNull Set<String> keys() {
        return entries.keySet();
    }

    @Override
    public @Nullable ItemStack resolve(@NotNull String params) {
        return asSupplier(params).get();
    }

    @Override
    public @NotNull Supplier<@Nullable ItemStack> asSupplier(@NotNull String params) {
        return entries.getOrDefault(params, emptySupplier());
    }

    private Map<String, ItemGroup> readEntries(ConfigurationNode cfg) throws ConfigurateException {
        Map<String, ItemGroup> parsed = new LinkedHashMap<>();
        for (var entry : cfg.childrenMap().entrySet()) {
            String name = String.valueOf(entry.getKey());
            ItemGroup value = entry.getValue().get(ItemGroup.class);
            if (value == null) {
                warn("Couldn't load '" + name + "' entry from " + CFG_FILE + ", skipping it");
                continue;
            }
            if (validateEntry(name, value)) {
                parsed.put(name, value);
            }
        }
        return parsed;
    }

    private boolean validateEntry(String name, ItemGroup group) {
        if (hasItems(group)) {
            if (!Double.isFinite(group.airWeight()) || group.airWeight() < 0) {
                warn("Invalid air-weight for '" + name + "' (" + group.airWeight() + "), skipping it");
                return false;
            }
            return true;
        }
        if (group.value() == null || group.value().isBlank()) {
            warn("Couldn't load '" + name + "' group entry, skipping it");
            return false;
        }
        return true;
    }

    private @Nullable Supplier<@Nullable ItemStack> buildSupplier(String name, ItemGroup group, EntryLoader loader) {
        List<GroupItem> items = group.items();
        return items != null && !items.isEmpty()
                ? buildRandom(name, group.airWeight(), items, loader)
                : buildRedirect(name, group, loader);
    }

    private @Nullable Supplier<@Nullable ItemStack> buildRedirect(String name, ItemGroup group, EntryLoader loader) {
        String value = group.value();
        if (value == null) return null;
        return buildItemSupplier(value, group.cache(), group.overrideAmount(), name, loader);
    }

    private @Nullable Supplier<@Nullable ItemStack> buildRandom(
            String name,
            double airWeight,
            List<GroupItem> items,
            EntryLoader loader
    ) {
        WeightedPicker.Composer<Supplier<ItemStack>> composer = new WeightedPicker.Composer<>();
        if (airWeight > 0) {
            composer.add(emptySupplier(), airWeight);
        }
        for (GroupItem item : items) {
            addItem(composer, item, name, loader);
        }
        if (composer.isEmpty()) {
            warn("Group '" + name + "' has no valid entries, skipping it");
            return null;
        }
        WeightedPicker<Supplier<ItemStack>> picker = composer.finish();
        return () -> picker.next().get();
    }

    private void addItem(
            WeightedPicker.Composer<Supplier<ItemStack>> composer,
            @Nullable GroupItem item,
            String groupName,
            EntryLoader loader
    ) {
        if (item == null || item.value() == null || item.value().isBlank()) {
            warn("Skipping invalid item entry in group '" + groupName + "'");
            return;
        }
        String value = item.value();
        double weight = item.weight() != null ? item.weight() : 1.0;
        if (!Double.isFinite(weight) || weight <= 0) {
            warn("Invalid weight (" + weight + ") for '" + value + "' in group '" + groupName + "', skipping item");
            return;
        }
        Supplier<ItemStack> wrapped = buildItemSupplier(value, item.cache(), item.overrideAmount(), groupName, loader);
        if (wrapped != null) {
            composer.add(wrapped, weight);
        }
    }

    private @Nullable Supplier<@Nullable ItemStack> buildItemSupplier(
            String value,
            boolean cache,
            @Nullable String overrideAmount,
            String groupName,
            EntryLoader loader
    ) {
        Supplier<ItemStack> target = loader.resolveTarget(value);
        if (target == null) {
            warn("Couldn't resolve target '" + value + "' for '" + groupName + "', skipping it");
            return null;
        }
        if (cache) {
            ItemStack cached = target.get();
            if (cached == null) {
                warn("Couldn't resolve target '" + value + "' for '" + groupName + "', skipping it");
                return null;
            }
            target = cached::clone;
        }
        return overrideAmount != null ? wrapAmount(target, overrideAmount, groupName) : target;
    }

    private @Nullable Supplier<@Nullable ItemStack> wrapAmount(
            Supplier<@Nullable ItemStack> supplier,
            String rawAmount,
            String entryName
    ) {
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
                : () -> (int) RngUtils.inRange(min, (long) max + 1);
    }

    private void warn(String message) {
        itemize.getLogger().warning(message);
    }

    private static boolean hasItems(ItemGroup group) {
        return group.items() != null && !group.items().isEmpty();
    }

    @ConfigSerializable
    protected record ItemGroup(
            @Nullable String value,
            @Nullable String overrideAmount,
            boolean cache,
            double airWeight,
            @Nullable List<@Nullable GroupItem> items
    ) { }

    @ConfigSerializable
    protected record GroupItem(
            @Nullable String value,
            @Nullable String overrideAmount,
            @Nullable Double weight,
            boolean cache
    ) { }

    private final class EntryLoader {
        private final ResolvingChief<ItemStack> chief;
        private final Map<String, ItemGroup> rawEntries;
        private final Map<String, Supplier<ItemStack>> resolved;
        private final Set<String> visiting = new HashSet<>();
        private final Set<String> failed = new HashSet<>();

        private EntryLoader(ResolvingChief<ItemStack> chief, Map<String, ItemGroup> rawEntries) {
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

            ItemGroup entry = rawEntries.get(name);
            if (entry == null) return null;

            if (!visiting.add(name)) {
                warn("Cyclic entry detected involving '" + name + "' in " + CFG_FILE + ", skipping it");
                failed.add(name);
                return null;
            }

            Supplier<ItemStack> built;
            try {
                built = buildSupplier(name, entry, this);
            } finally {
                visiting.remove(name);
            }

            if (built == null) {
                failed.add(name);
                return null;
            }
            resolved.put(name, built);
            return built;
        }

        private @Nullable Supplier<@Nullable ItemStack> resolveTarget(String value) {
            String[] split = value.split(" ", 2);
            if (chief.getResolver(split[0]) == GroupItemResolver.this) {
                return resolveEntry(split.length > 1 ? split[1] : "");
            }
            return chief.resolvingSupplier(value);
        }
    }
}
