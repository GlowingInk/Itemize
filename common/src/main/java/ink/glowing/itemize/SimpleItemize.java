package ink.glowing.itemize;

import net.kyori.adventure.key.Key;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurateException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;

public class SimpleItemize implements Itemize {
    protected final Map<Class<?>, Map<Key, ResolvingChief<?>>> chiefs;
    protected final Itemize.Platform platform;
    private volatile boolean ready;
    private @Nullable List<Consumer<Itemize>> readyCallbacks = new ArrayList<>();

    public SimpleItemize(@NotNull Platform platform) {
        this.platform = platform;
        this.chiefs = new ConcurrentHashMap<>();
    }

    @Override
    public boolean isReady() {
        return ready;
    }

    @Override
    public void whenReady(@NotNull Consumer<@NotNull Itemize> callback) {
        boolean runNow;
        synchronized (this) {
            runNow = ready;
            if (!runNow && readyCallbacks != null) {
                readyCallbacks.add(callback);
            }
        }
        if (runNow) {
            callback.accept(this);
        }
    }

    public void markReady() {
        List<Consumer<Itemize>> pending;
        synchronized (this) {
            if (ready) return;
            ready = true;
            pending = readyCallbacks;
            readyCallbacks = null;
        }
        if (pending == null) return;
        for (Consumer<Itemize> callback : pending) {
            try {
                callback.accept(this);
            } catch (Exception ex) {
                getLogger().log(Level.SEVERE, "Got an error while running Itemize ready callback", ex);
            }
        }
    }

    @Override
    public void reload() throws ConfigurateException {
        List<Exception> exceptions = new ArrayList<>();
        for (var typedChiefs : chiefs.entrySet()) {
            for (var chief : typedChiefs.getValue().entrySet()) {
                try {
                    chief.getValue().reload();
                } catch (Exception ex) {
                    exceptions.add(ex);
                }
            }
        }
        if (!exceptions.isEmpty()) {
            ConfigurateException parentEx = new ConfigurateException("Failed to reload " + exceptions.size() + " Chiefs");
            exceptions.forEach(parentEx::addSuppressed);
            throw parentEx;
        }
    }

    @Override
    public boolean hasKeyedChief(@NotNull Key key, @NotNull Class<?> type) {
        var typedChiefs = chiefs.get(type);
        return typedChiefs != null && typedChiefs.containsKey(key);
    }

    @SuppressWarnings("unchecked")
    @Override
    public @Nullable <T> ResolvingChief<T> enforceKeyedChief(@NotNull Key key, @NotNull Class<T> type, @NotNull ResolvingChief<T> chief) {
        var typedChiefs = chiefs.computeIfAbsent(type, _ -> new ConcurrentHashMap<>());
        ResolvingChief<T>[] previous = new ResolvingChief[1];
        typedChiefs.compute(key, (_, existing) -> {
            ResolvingChief<T> oldChief = (ResolvingChief<T>) existing;
            previous[0] = oldChief;
            if (oldChief != null && oldChief != chief) {
                oldChief.forEachResolver(chief::addResolver);
            }
            return chief;
        });
        return previous[0];
    }

    @SuppressWarnings("unchecked")
    @Override
    public @NotNull <T> ResolvingChief<T> getKeyedChief(@NotNull Key key, @NotNull Class<T> type) {
        return (ResolvingChief<T>) chiefs
                .computeIfAbsent(type, _ -> new ConcurrentHashMap<>())
                .computeIfAbsent(key, _ -> new SimpleResolvingChief<>());
    }

    @SuppressWarnings("unchecked")
    @Override
    public @Nullable <T> ResolvingChief<T> getKeyedChief(@NotNull Key key, @NotNull Class<T> type, boolean create) {
        Map<Key, ResolvingChief<?>> typeMap = chiefs.get(type);

        if (typeMap == null) {
            return create ? getKeyedChief(key, type) : null;
        }

        ResolvingChief<?> chief = typeMap.get(key);
        return chief != null
                ? (ResolvingChief<T>) chief
                : (create ? getKeyedChief(key, type) : null);
    }

    @Override
    public @NotNull Platform getPlatform() {
        return platform;
    }
}
