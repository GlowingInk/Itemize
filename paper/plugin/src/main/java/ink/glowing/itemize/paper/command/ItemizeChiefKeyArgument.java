package ink.glowing.itemize.paper.command;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.ResolvingChief;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import net.kyori.adventure.key.Key;
import org.intellij.lang.annotations.Subst;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

public record ItemizeChiefKeyArgument(@NotNull Supplier<ResolvingChief<?>> chiefSupplier) implements CustomArgumentType.Converted<@NotNull Key, @NotNull Key> {
    public ItemizeChiefKeyArgument(@NotNull ResolvingChief<?> chief) {
        this(() -> chief);
    }

    @Override
    public @NotNull Key convert(@NotNull Key key) {
        if (!key.namespace().equals(Key.MINECRAFT_NAMESPACE)) return key;
        @Subst("value") String value = key.value();
        return Itemize.itemizeKey(value);
    }

    @Override
    public @NotNull ArgumentType<Key> getNativeType() {
        return ArgumentTypes.key();
    }

    @Override
    public @NotNull <S> CompletableFuture<Suggestions> listSuggestions(
            @NotNull CommandContext<S> context,
            @NotNull SuggestionsBuilder builder
    ) {
        ResolvingChief<?> chief = chiefSupplier.get();
        String remaining = builder.getRemainingLowerCase();
        Set<String> addedShort = new HashSet<>(chief.resolversCount());
        chief.forEachResolver((key, _) -> {
            String fullKey = key.toString();
            if (fullKey.startsWith(remaining)) builder.suggest(fullKey);
            String shortKey = key.value();
            if (addedShort.add(shortKey) && shortKey.startsWith(remaining)) builder.suggest(shortKey);
        });
        return CompletableFuture.completedFuture(builder.build());
    }
}
