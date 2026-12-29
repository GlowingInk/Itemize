package ink.glowing.itemize.paper.item;

import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.Resolver;
import ink.glowing.itemize.ResolvingChief;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurateException;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

public class BukkitItemResolver extends ItemResolver implements Resolver.WithKeys {
    private static final String CFG_FILE = "item-bukkit.yml";

    private final Itemize itemize;
    private final File file;
    private final Object lock = new Object();
    private volatile Map<String, ItemStack> items = Map.of();

    public BukkitItemResolver(@NotNull Itemize itemize) {
        super(Itemize.itemizeKey("bukkit"));
        this.itemize = itemize;
        this.file = new File(itemize.getPlatform().getDataFolder(), CFG_FILE);
    }

    @Override
    public void reload(@NotNull ResolvingChief<ItemStack> chief) throws ConfigurateException {
        synchronized (lock) {
            try {
                items = readEntries(loadConfig());
            } catch (IOException | InvalidConfigurationException ex) {
                throw new ConfigurateException(ex);
            }
        }
    }

    @Override
    public @Nullable ItemStack resolve(@NotNull String params) {
        ItemStack item = items.get(params);
        return item != null ? item.clone() : null;
    }

    @Override
    public @NotNull Supplier<@Nullable ItemStack> asSupplier(@NotNull String params) {
        ItemStack item = items.get(params);
        return item != null ? item::clone : Resolver.emptySupplier();
    }

    @Override
    public @NotNull Set<String> keys() {
        return items.keySet();
    }

    /**
     * Save an item into {@code item-bukkit.yml} under the given key and refresh the resolver cache.
     * @param name entry key (dot-separated sections are supported)
     * @param item item to save
     * @return {@code true} if an existing item entry was replaced; {@code false} otherwise
     */
    public boolean save(@NotNull String name, @NotNull ItemStack item) throws IOException {
        if (isInvalidKey(name)) {
            throw new IllegalArgumentException("Invalid item name: " + name);
        }
        ItemStack copy = item.clone();
        synchronized (lock) {
            YamlConfiguration cfg;
            try {
                cfg = loadConfig();
            } catch (InvalidConfigurationException ex) {
                throw new IOException("Failed to load " + CFG_FILE, ex);
            }
            boolean replaced = cfg.isItemStack(name);
            cfg.set(name, copy);
            cfg.save(file);
            items = readEntries(cfg);
            return replaced;
        }
    }

    public static boolean isInvalidKey(@NotNull String name) {
        return name.isBlank() || name.startsWith(".") || name.endsWith(".") || name.contains("..");
    }

    private YamlConfiguration loadConfig() throws IOException, InvalidConfigurationException {
        itemize.getPlatform().prepareFile(CFG_FILE, true);
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.load(file);
        return cfg;
    }

    private Map<String, ItemStack> readEntries(YamlConfiguration cfg) {
        Map<String, ItemStack> parsed = new HashMap<>();
        for (String key : cfg.getKeys(true)) {
            Object value = cfg.get(key);
            if (value instanceof ConfigurationSection) continue;
            if (value instanceof ItemStack item) {
                parsed.put(key, item.clone());
            } else {
                itemize.getLogger().warning("Couldn't load '" + key + "' entry from " + CFG_FILE + ", skipping it");
            }
        }
        return Map.copyOf(parsed);
    }
}
