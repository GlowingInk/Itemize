package ink.glowing.itemize.paper.item;

import ink.glowing.itemize.Itemize;
import ink.glowing.itemize.Resolver;
import ink.glowing.utils.rng.RngUtils;
import ink.glowing.utils.rng.weight.WeightedPicker;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;

import java.util.List;
import java.util.function.Supplier;

import static ink.glowing.itemize.Resolver.emptySupplier;

public class RandomItemResolver extends ConfigItemResolver<RandomItemResolver.RandomGroup> {
    public RandomItemResolver(@NotNull Itemize itemize) {
        super(Itemize.itemizeKey("random"), itemize, "item-random.yml", RandomGroup.class);
    }

    @Override
    protected boolean validateEntry(@NotNull String name, @NotNull RandomGroup group) {
        if (!Double.isFinite(group.airWeight()) || group.airWeight() < 0) {
            warn("Invalid air-weight for '" + name + "' (" + group.airWeight() + "), skipping it");
            return false;
        }
        return true;
    }

    @Override
    protected @Nullable Supplier<@Nullable ItemStack> buildSupplier(
            @NotNull String name,
            @NotNull RandomGroup group,
            @NotNull TargetResolver targets
    ) {
        WeightedPicker.Composer<Supplier<ItemStack>> composer = new WeightedPicker.Composer<>();
        if (group.airWeight() > 0) {
            composer.add(emptySupplier(), group.airWeight());
        }
        if (group.items() != null) {
            for (RandomItem item : group.items()) {
                addItem(composer, item, name, targets);
            }
        }
        if (composer.isEmpty()) {
            warn("Random group '" + name + "' has no valid entries, skipping it");
            return null;
        }
        WeightedPicker<Supplier<ItemStack>> picker = composer.finish();
        return () -> picker.next(RngUtils.threadRandom()).get();
    }

    private void addItem(
            WeightedPicker.Composer<Supplier<ItemStack>> composer,
            @Nullable RandomItem item,
            String groupName,
            TargetResolver targets
    ) {
        if (item == null || item.value() == null || item.value().isBlank()) {
            warn("Skipping invalid random item entry in group '" + groupName + "'");
            return;
        }
        String value = item.value();
        double weight = item.weight() != null ? item.weight() : 1.0;
        if (!Double.isFinite(weight) || weight <= 0) {
            warn("Invalid weight (" + weight + ") for '" + value + "' in group '" + groupName + "', skipping item");
            return;
        }
        Supplier<ItemStack> target = targets.resolve(value);
        if (target == null || target == Resolver.EMPTY_SUPPLIER) {
            warn("Couldn't resolve target '" + value + "' in group '" + groupName + "', skipping item");
            return;
        }
        Supplier<ItemStack> wrapped = wrapAmount(target, item.overrideAmount(), groupName);
        if (wrapped != null) {
            composer.add(wrapped, weight);
        }
    }

    @ConfigSerializable
    protected record RandomGroup(double airWeight, @Nullable List<@Nullable RandomItem> items) { }

    @ConfigSerializable
    protected record RandomItem(
            @Nullable String value,
            @Nullable String overrideAmount,
            @Nullable Double weight
    ) { }
}
