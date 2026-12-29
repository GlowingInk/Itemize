package ink.glowing.itemize.paper.command;

import com.google.common.collect.ContiguousSet;
import com.google.common.collect.DiscreteDomain;
import com.google.common.collect.Range;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.Resolver;
import ink.glowing.itemize.paper.ItemizePaper;
import ink.glowing.itemize.paper.item.BukkitItemResolver;
import ink.glowing.text.InkyMessage;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.range.IntegerRangeProvider;
import io.papermc.paper.command.brigadier.argument.resolvers.BlockPositionResolver;
import io.papermc.paper.command.brigadier.argument.resolvers.FinePositionResolver;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import io.papermc.paper.math.BlockPosition;
import io.papermc.paper.math.FinePosition;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurateException;

import java.io.IOException;
import java.util.Collection;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;

import static com.mojang.brigadier.arguments.StringArgumentType.greedyString;
import static ink.glowing.itemize.paper.util.CommandUtils.*;
import static ink.glowing.text.InkyMessage.inkyMessage;
import static io.papermc.paper.command.brigadier.Commands.argument;
import static io.papermc.paper.command.brigadier.Commands.literal;
import static io.papermc.paper.command.brigadier.argument.ArgumentTypes.*;

@SuppressWarnings("UnstableApiUsage")
@ApiStatus.Internal
public class ItemizeCommand {
    private final Supplier<ItemizePaper> itemizePlugin;
    private final ItemizeChiefKeyArgument itemKeyArg;
    private final ItemizeChiefKeyArgument textKeyArg;

    public ItemizeCommand(@NotNull Supplier<ItemizePaper> itemizePlugin) {
        this.itemizePlugin = itemizePlugin;
        this.itemKeyArg = new ItemizeChiefKeyArgument(() -> plugin().items());
        this.textKeyArg = new ItemizeChiefKeyArgument(() -> plugin().texts());
    }

    private ItemizePaper plugin() {
        return Objects.requireNonNull(itemizePlugin.get(), "Itemize plugin is not initialized yet");
    }

    public void register(@NotNull Commands dispatcher) {
        var itemCmd = literal("item")
                .requires(hasPermission("itemize.command.item"))
                .executes(itemHelp())
                .then(literal("help").executes(itemHelp()))
                .then(literal("list").executes(itemList()));
        registerAction(itemCmd, "item", "get", isPlayer(), output -> itemArg(itemGet(output)));
        registerAction(itemCmd, "item", "give", this::itemGiveArg);
        registerAction(itemCmd, "item", "drop", output -> itemDropArg(output, false));
        registerAction(itemCmd, "item", "ndrop", output -> itemDropArg(output, true));
        registerAction(itemCmd, "item", "fill", this::itemFillArg);
        registerAction(itemCmd, "item", "put", this::itemPutArg);
        registerAction(itemCmd, "item", "save", isPlayer(), this::itemSaveArg);

        var textCmd = literal("text")
                .requires(hasPermission("itemize.command.text"))
                .executes(textHelp())
                .then(literal("help").executes(textHelp()))
                .then(literal("list").executes(textList()));
        registerAction(textCmd, "text", "send", this::textSendArg);
        registerAction(textCmd, "text", "broadcast", output -> textArg(textBroadcast(output)));

        dispatcher.register(literal("itemize")
                .requires(hasPermission("itemize.command"))
                .executes(help())
                .then(literal("help").executes(help()))
                .then(literal("reload")
                        .requires(hasPermission("itemize.command.reload"))
                        .executes(reload()))
                .then(itemCmd)
                .then(textCmd)
                .build());
    }

    private void registerAction(
            LiteralArgumentBuilder<CommandSourceStack> parent,
            String group,
            String name,
            Function<Boolean, ArgumentBuilder<CommandSourceStack, ?>> argFactory
    ) {
        registerAction(parent, group, name, null, argFactory);
    }

    private void registerAction(
            LiteralArgumentBuilder<CommandSourceStack> parent,
            String group,
            String name,
            @Nullable Predicate<CommandSourceStack> extraRequirement,
            Function<Boolean, ArgumentBuilder<CommandSourceStack, ?>> argFactory
    ) {
        Predicate<CommandSourceStack> requirement = hasPermission("itemize.command." + group + "." + name);
        if (extraRequirement != null) requirement = requirement.and(extraRequirement);
        parent.then(literal(name).requires(requirement).then(argFactory.apply(true)));
        parent.then(literal("s" + name).requires(requirement).then(argFactory.apply(false)));
    }

    private Command<CommandSourceStack> help() {
        return node((_, sender) -> {
            sendInky(sender, "&6&lItemize " + plugin().getPluginMeta().getVersion());
            sendInky(sender, "&[&a/itemize item](click:suggest /itemize item) &7- item resolver subcommand");
            sendInky(sender, "&[&a/itemize text](click:suggest /itemize text) &7- text resolver subcommand");
        });
    }

    private Command<CommandSourceStack> reload() {
        return node((_, sender) -> {
            ItemizePaper plugin = plugin();
            try {
                plugin.getItemize().reload();
                sendFine(sender, "Reloaded Itemize", true);
            } catch (ConfigurateException e) {
                sendError(sender, "Couldn't reload the plugin, see console logs", true);
                plugin.getLogger().log(Level.SEVERE, "Couldn't reload the plugin", e);
            }
        });
    }

    private Command<CommandSourceStack> itemHelp() {
        return node((_, sender) -> {
            sendInky(sender, "&6&lItem Resolver &7(/itemize item ...)");
            sendInky(sender, "  &[&alist](click:suggest /itemize item list) &7- list registered resolvers");
            sendInky(sender, "  &[&aget <key> <value>](click:suggest /itemize item get ) &7- resolve item");
            sendInky(sender, "  &[&agive <player> <key> <value>](click:suggest /itemize item give ) &7- resolve and give item");
            sendInky(sender, "  &[&adrop <world> <position> <key> <value>](click:suggest /itemize item drop ) &7- resolve and drop item");
            sendInky(sender, "  &[&androp <world> <position> <key> <value>](click:suggest /itemize item ndrop ) &7- resolve and drop item naturally");
            sendInky(sender, "  &[&afill <world> <position> <key> <value>](click:suggest /itemize item fill ) &7- fill a block using resolver");
            sendInky(sender, "  &[&aput <world> <position> <slots|add> <key> <value>](click:suggest /itemize item put ) &7- put an item into a block using resolver");
            sendInky(sender, "  &[&asave <name>](click:suggest /itemize item save ) &7- save held item to item-bukkit.yml");
            sendInky(sender, "&[&7&o(add \"s\" before action subcommand to disable text output)](hover:text &fE.g. /itemize item sget vanilla diamond)");
        });
    }

    private Command<CommandSourceStack> itemList() {
        return node((_, sender) -> {
            var chief = plugin().items();
            sendInky(sender, "&6&lItem Resolvers (" + chief.resolversCount() + ")");
            chief.forEachResolver((key, _) -> sendInky(sender, "&7- &a" + key));
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> itemArg(Command<CommandSourceStack> action) {
        return resolverArg(itemKeyArg, action);
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> textArg(Command<CommandSourceStack> action) {
        return resolverArg(textKeyArg, action);
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> resolverArg(
            ItemizeChiefKeyArgument keyArg,
            Command<CommandSourceStack> action
    ) {
        return argument("key", keyArg).then(
                argument("params", greedyString())
                        .suggests((context, builder) -> {
                            Key key = context.getArgument("key", Key.class);
                            if (keyArg.chiefSupplier().get().getResolver(key) instanceof Resolver.WithKeys withKeys) {
                                suggestKeys(withKeys.keys(), builder);
                            }
                            return builder.buildFuture();
                        })
                        .executes(action)
        );
    }

    private Command<CommandSourceStack> itemGet(boolean output) {
        return node((context, sender) -> {
            if (!(sender instanceof Player player)) {
                sendError(sender, "Only players can use this command", output);
                return;
            }
            Supplier<ItemStack> supplier = resolveItemSupplier(context, sender, output);
            if (supplier == null) return;
            ItemStack item = supplier.get();
            if (item == null) {
                sendError(sender, "Resolver couldn't generate item", output);
                return;
            }
            player.getScheduler().run(plugin(), (_) -> {
                var leftover = player.getInventory().addItem(item);
                if (leftover.isEmpty()) {
                    sendFine(player, "Gave &{lang:" + item.translationKey() + "} x " + item.getAmount(), output);
                    return;
                }
                int remaining = leftover.values().stream().mapToInt(ItemStack::getAmount).sum();
                int given = item.getAmount() - remaining;
                if (given > 0) {
                    sendFine(player, "Gave &{lang:" + item.translationKey() + "} x " + given + " (inventory full, " + remaining + " didn't fit)", output);
                } else {
                    sendError(player, "Couldn't give item - inventory is full", output);
                }
            }, null);
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> itemGiveArg(boolean output) {
        return argument("player", players()).then(itemArg(itemGive(output)));
    }

    private Command<CommandSourceStack> itemGive(boolean output) {
        return node((context, sender) -> {
            Supplier<ItemStack> supplier = resolveItemSupplier(context, sender, output);
            if (supplier == null) return;
            var players = context.getArgument("player", PlayerSelectorArgumentResolver.class).resolve(context.getSource());
            if (players.isEmpty()) {
                sendError(sender, "There's no players selected", output);
                return;
            }
            AtomicInteger remaining = new AtomicInteger(players.size());
            AtomicInteger succeeded = new AtomicInteger(0);
            Runnable reportIfDone = () -> {
                if (remaining.decrementAndGet() == 0 && succeeded.get() > 0) {
                    sendFine(sender, "Gave items to " + succeeded.get() + " players", output);
                }
            };
            ItemizePaper plugin = plugin();
            for (Player player : players) {
                player.getScheduler().run(
                        plugin,
                        (_) -> {
                            ItemStack item = supplier.get();
                            if (item != null) {
                                player.getInventory().addItem(item); // TODO Handle when not enough space in inv
                                succeeded.incrementAndGet();
                            } else {
                                sendError(sender, "Resolver couldn't generate item for " + player.getName(), output);
                            }
                            reportIfDone.run();
                        },
                        () -> {
                            sendError(sender, "Couldn't give " + player.getName() + " an item - they went offline", output);
                            reportIfDone.run();
                        }
                );
            }
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> itemDropArg(boolean output, boolean natural) {
        return argument("world", world()).then(
                argument("position", finePosition()).then(itemArg(itemDrop(output, natural)))
        );
    }

    private Command<CommandSourceStack> itemDrop(boolean output, boolean natural) {
        return node((context, sender) -> {
            Supplier<ItemStack> supplier = resolveItemSupplier(context, sender, output);
            if (supplier == null) return;
            ItemizePaper plugin = plugin();
            World world = context.getArgument("world", World.class);
            FinePosition position = context.getArgument("position", FinePositionResolver.class).resolve(context.getSource());
            plugin.getServer().getRegionScheduler().execute(
                    plugin,
                    world,
                    position.blockX() >> 4,
                    position.blockZ() >> 4,
                    () -> {
                        ItemStack item = supplier.get();
                        if (item == null || item.isEmpty()) {
                            sendError(sender, "Resolver couldn't generate item", output);
                            return;
                        }
                        Location location = position.toLocation(world);
                        if (natural) {
                            world.dropItemNaturally(location, item);
                        } else {
                            world.dropItem(location, item);
                        }
                        sendFine(sender, "Dropped &{lang:" + item.translationKey() + "} x " + item.getAmount(), output);
                    }
            );
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> itemFillArg(boolean output) {
        return argument("world", world()).then(argument("position", blockPosition()).then(itemArg(itemFill(output))));
    }

    private Command<CommandSourceStack> itemFill(boolean output) {
        return node((context, sender) -> {
            Supplier<ItemStack> supplier = resolveItemSupplier(context, sender, output);
            if (supplier == null) return;
            withBlockInventory(context, sender, output, inv -> {
                for (int i = 0; i < inv.getSize(); i++) {
                    inv.setItem(i, supplier.get());
                }
                sendFine(sender, "Filled block inventory with items", output);
            });
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> itemPutArg(boolean output) {
        return argument("world", world()).then(argument("position", blockPosition())
                .then(argument("slots", integerRange()).then(itemArg(itemPutSlots(output))))
                .then(literal("add").then(itemArg(itemPutAdd(output))))
        );
    }

    private Command<CommandSourceStack> itemPutSlots(boolean output) {
        return node((context, sender) -> {
            Supplier<ItemStack> supplier = resolveItemSupplier(context, sender, output);
            if (supplier == null) return;
            Range<Integer> slots = context.getArgument("slots", IntegerRangeProvider.class).range();
            withBlockInventory(context, sender, output, inv -> {
                int size = inv.getSize();
                if (size <= 0) {
                    sendError(sender, "Block inventory has no slots", output);
                    return;
                }
                Range<Integer> validBounds = Range.closed(0, size - 1);
                if (!slots.isConnected(validBounds)) {
                    sendError(sender, "No valid slots in range for inventory of size " + size, output);
                    return;
                }
                ContiguousSet<Integer> targetSlots = ContiguousSet.create(slots.intersection(validBounds), DiscreteDomain.integers());
                if (targetSlots.isEmpty()) {
                    sendError(sender, "No valid slots in range for inventory of size " + size, output);
                    return;
                }
                for (int slot : targetSlots) {
                    inv.setItem(slot, supplier.get());
                }
                sendFine(sender, "Put items into " + targetSlots.size() + " slot(s) of block inventory", output);
            });
        });
    }

    private Command<CommandSourceStack> itemPutAdd(boolean output) {
        return node((context, sender) -> {
            Supplier<ItemStack> supplier = resolveItemSupplier(context, sender, output);
            if (supplier == null) return;
            withBlockInventory(context, sender, output, inv -> {
                ItemStack item = supplier.get();
                if (item == null) {
                    sendError(sender, "Resolver couldn't generate item", output);
                    return;
                }
                var leftover = inv.addItem(item);
                if (leftover.isEmpty()) {
                    sendFine(sender, "Added item into a block inventory", output);
                    return;
                }
                int remaining = leftover.values().stream().mapToInt(ItemStack::getAmount).sum();
                int added = item.getAmount() - remaining;
                if (added > 0) {
                    sendFine(sender, "Added " + added + " item(s) into a block inventory (" + remaining + " didn't fit)", output);
                } else {
                    sendError(sender, "Block inventory is full", output);
                }
            });
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> itemSaveArg(boolean output) {
        return argument("name", greedyString())
                .suggests((_, builder) -> {
                    BukkitItemResolver resolver = getBukkitResolver();
                    if (resolver != null) {
                        suggestKeys(resolver.keys(), builder);
                    }
                    return builder.buildFuture();
                })
                .executes(itemSave(output));
    }

    private Command<CommandSourceStack> itemSave(boolean output) {
        return node((context, sender) -> {
            if (!(sender instanceof Player player)) {
                sendError(sender, "Only players can use this command", output);
                return;
            }
            BukkitItemResolver bukkitResolver = getBukkitResolver();
            if (bukkitResolver == null) {
                sendError(sender, "Bukkit item resolver is not registered", output);
                return;
            }
            String name = context.getArgument("name", String.class).trim();
            if (BukkitItemResolver.isInvalidKey(name)) {
                sendError(sender, "Invalid item name '" + InkyMessage.escape(name) + "'", output);
                return;
            }
            ItemizePaper plugin = plugin();
            player.getScheduler().run(plugin, (_) -> {
                ItemStack item = player.getInventory().getItemInMainHand();
                if (item.isEmpty()) {
                    sendError(player, "Hold an item in your main hand", output);
                    return;
                }
                ItemStack copy = item.clone();
                try {
                    boolean replaced = bukkitResolver.save(name, copy);
                    String verb = replaced ? "Updated" : "Saved";
                    sendFine(player, verb + " &{lang:" + copy.translationKey() + "} x " + copy.getAmount() + " as '&f" + InkyMessage.escape(name) + "&r'", output);
                } catch (IOException ex) {
                    sendError(player, "Couldn't save item to item-bukkit.yml, see console logs", output);
                    plugin.getLogger().log(Level.SEVERE, "Couldn't save item '" + name + "' to item-bukkit.yml", ex);
                }
            }, null);
        });
    }

    private Command<CommandSourceStack> textHelp() {
        return node((_, sender) -> {
            sendInky(sender, "&6&lText Resolver &7(/itemize text ...)");
            sendInky(sender, "  &[&alist](click:suggest /itemize text list) &7- list registered resolvers");
            sendInky(sender, "  &[&asend <player> <key> <value>](click:suggest /itemize text send ) &7- resolve and send message");
            sendInky(sender, "  &[&abroadcast <key> <value>](click:suggest /itemize text broadcast ) &7- resolve and broadcast message");
            sendInky(sender, "&[&7&o(add \"s\" before action subcommand to disable text output)](hover:text &fE.g. /itemize text ssend @p minimessage <red>Hi)");
        });
    }

    private Command<CommandSourceStack> textList() {
        return node((_, sender) -> {
            var chief = plugin().texts();
            sendInky(sender, "&6&lText Resolvers (" + chief.resolversCount() + ")");
            chief.forEachResolver((key, _) -> sendInky(sender, "&7- &a" + key));
        });
    }

    private RequiredArgumentBuilder<CommandSourceStack, ?> textSendArg(boolean output) {
        return argument("player", players()).then(textArg(textSend(output)));
    }

    private Command<CommandSourceStack> textSend(boolean output) {
        return node((context, sender) -> {
            Component message = resolveText(context, sender, output);
            if (message == null) return;
            var players = context.getArgument("player", PlayerSelectorArgumentResolver.class).resolve(context.getSource());
            if (players.isEmpty()) {
                sendError(sender, "There's no players selected", output);
                return;
            }
            for (Player player : players) {
                player.sendMessage(message);
            }
            sendFine(sender, "Sent message to " + players.size() + " player(s)", output);
        });
    }

    private Command<CommandSourceStack> textBroadcast(boolean output) {
        return node((context, sender) -> {
            Component message = resolveText(context, sender, output);
            if (message == null) return;
            plugin().getServer().broadcast(message);
            sendFine(sender, "Broadcasted message", output);
        });
    }

    private @Nullable Component resolveText(
            CommandContext<CommandSourceStack> context,
            CommandSender sender,
            boolean output
    ) {
        ItemizePaper plugin = plugin();
        Key key = context.getArgument("key", Key.class);
        if (!plugin.texts().hasResolver(key)) {
            sendError(sender, "Unable to get text - no resolvers with the key &n" + key, output);
            return null;
        }
        Component text = plugin.texts().resolve(key, context.getArgument("params", String.class));
        if (text == null) {
            sendError(sender, "Resolver couldn't generate text", output);
            return null;
        }
        return text;
    }

    private @Nullable BukkitItemResolver getBukkitResolver() {
        return plugin().items().getResolver(Itemize.itemizeKey("bukkit")) instanceof BukkitItemResolver resolver
                ? resolver
                : null;
    }

    private @Nullable Supplier<@Nullable ItemStack> resolveItemSupplier(
            CommandContext<CommandSourceStack> context,
            CommandSender sender,
            boolean output
    ) {
        ItemizePaper plugin = plugin();
        Key key = context.getArgument("key", Key.class);
        if (!plugin.items().hasResolver(key)) {
            sendError(sender, "Unable to get item - no resolvers with the key &n" + key, output);
            return null;
        }
        Supplier<ItemStack> supplier = plugin.items().resolvingSupplier(key, context.getArgument("params", String.class));
        if (supplier == null) {
            sendError(sender, "Resolver couldn't generate item", output);
            return null;
        }
        return supplier;
    }

    private void withBlockInventory(
            CommandContext<CommandSourceStack> context,
            CommandSender sender,
            boolean output,
            Consumer<Inventory> action
    ) throws CommandSyntaxException {
        ItemizePaper plugin = plugin();
        World world = context.getArgument("world", World.class);
        BlockPosition position = context.getArgument("position", BlockPositionResolver.class).resolve(context.getSource());
        plugin.getServer().getRegionScheduler().execute(
                plugin,
                world,
                position.blockX() >> 4,
                position.blockZ() >> 4,
                () -> {
                    Block block = world.getBlockAt(position.blockX(), position.blockY(), position.blockZ());
                    if (block.getState(false) instanceof InventoryHolder invHolder) {
                        action.accept(invHolder.getInventory());
                    } else {
                        sendError(sender, "Block doesn't have an inventory", output);
                    }
                }
        );
    }

    private static void suggestKeys(Collection<String> keys, SuggestionsBuilder builder) {
        String remaining = builder.getRemainingLowerCase();
        for (String key : keys) {
            if (key.toLowerCase(Locale.ROOT).startsWith(remaining)) builder.suggest(key);
        }
    }

    private static void sendInky(Audience audience, String msg) {
        audience.sendMessage(inkyMessage().deserialize(msg));
    }

    private static void sendFine(Audience audience, String msg, boolean output) {
        if (output) sendInky(audience, "&6Itemize>&r " + msg);
    }

    private static void sendError(Audience audience, String msg, boolean output) {
        if (output) sendInky(audience, "&cItemize>&r " + msg);
    }
}
