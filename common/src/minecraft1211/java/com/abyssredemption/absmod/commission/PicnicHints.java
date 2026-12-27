package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.spirit.Picnic;
import com.abyssredemption.absmod.spirit.Picnic.Food;
import com.abyssredemption.absmod.spirit.Picnic.History;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import static com.abyssredemption.absmod.commission.JourneyHints.has;
import static com.abyssredemption.absmod.commission.JourneyHints.item;
import static com.abyssredemption.absmod.commission.JourneyHints.text;

/** Only the pinned player's actual invitation or their selected loaded spirit may supply a meal hint. */
final class PicnicHints {
    private PicnicHints() {}

    private static ItemStack bell(ServerPlayer player) {
        var bell = item("bond_bell");
        if (player.getMainHandItem().is(bell)) return player.getMainHandItem();
        if (player.getOffhandItem().is(bell)) return player.getOffhandItem();
        for (var stack : player.getInventory().items) if (stack.is(bell)) return stack;
        return ItemStack.EMPTY;
    }

    private static Food wanted(ServerPlayer player, Picnic.Wish wish) {
        return player.getFoodData().needsFood() && has(player, item(wish.treat().id())) ? wish.treat() : wish.drink();
    }

    private static Component missing(ServerPlayer player, History history, int seconds) {
        if (history == null) return text("picnic.protected");
        Food first = null;
        for (var food : Food.values()) {
            if (history.count(food) != 0) continue;
            boolean edible = food.drink() || player.getFoodData().needsFood();
            if (edible && has(player, item(food.id()))) {
                first = food;
                break;
            }
            if (first == null || !player.getFoodData().needsFood() && food.drink()) first = food;
        }
        if (first == null) return text("picnic.repeat");
        if (!first.drink() && !player.getFoodData().needsFood()) return text("picnic.hunger", first.shortName());
        return seconds > 0 ? text("picnic.try", seconds, first.shortName())
                : text("picnic.left", history.foodCount(), first.shortName());
    }

    static Component hint(ServerPlayer player, String key) {
        if (player.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        if (Picnic.awaiting(player)) return text("picnic.wait");
        var scene = Picnic.snapshot(player);
        if (scene != null) {
            int seconds = (scene.remainingTicks() + 19) / 20;
            if (key.equals("picnic.pair") && !scene.paired()) return text("picnic.next_pair");
            if (key.equals("picnic.camp") && !scene.camp()) return text("picnic.next_camp");
            if (key.equals("picnic.moon") && !scene.moon()) return text("picnic.at_night");
            if (key.equals("picnic.wish")) return text("picnic.try", seconds, wanted(player, scene.wish()).shortName());
            if (key.equals("picnic.album")) return missing(player, Picnic.read(player, scene.soul()), seconds);
            return text("picnic.eat", seconds);
        }
        var bell = bell(player);
        if (bell.isEmpty()) return text("tea.bell");
        var data = bell.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!data.hasUUID("absmod_tea_spirit")
                || !(player.serverLevel().getEntity(data.getUUID("absmod_tea_spirit")) instanceof BladeSpiritEntity guest)
                || !guest.isAlive() || guest.soulId() == null || !player.getUUID().equals(guest.ownerId())) {
            return text(player.getMainHandItem().getItem() instanceof MeowBladeItem ? "tea.summon" : "tea.choose");
        }
        return switch (key) {
            case "picnic.wish" -> text("picnic.prepare", wanted(player, Picnic.wish(player, guest.soulId())).shortName());
            case "picnic.pair" -> text("picnic.pair");
            case "picnic.camp" -> text("picnic.camp");
            case "picnic.moon" -> text("picnic.moon");
            case "picnic.album" -> missing(player, Picnic.read(player, guest.soulId()), 0);
            default -> text("tea.serve");
        };
    }
}
