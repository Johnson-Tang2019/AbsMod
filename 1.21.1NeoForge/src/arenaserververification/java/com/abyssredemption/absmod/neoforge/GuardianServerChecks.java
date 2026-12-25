package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianZone;
import com.abyssredemption.absmod.item.Petalweaver;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** Runs in the isolated server fixture. No client, TaCZ or quest API on the test class path is required. */
final class GuardianServerChecks {
    private GuardianServerChecks() {}

    static void verify(MinecraftServer server) {
        check(GuardianKind.values().length == 9, "roster");
        for (var kind : GuardianKind.values()) {
            var expected = kind.tier() < 5 ? Level.OVERWORLD : kind.tier() < 8 ? Level.NETHER : Level.END;
            var level = server.getLevel(kind.dimension());
            check(kind.dimension() == expected && level != null, "dimension " + kind);
            var type = BuiltInRegistries.ENTITY_TYPE.getOptional(kind.typeId()).orElseThrow();
            check(!type.canSerialize(), "persistent event boss " + kind);
            check(type.create(level) instanceof GuardianEncounter boss && boss.kind() == kind
                    && boss.getMaxHealth() == kind.health() && boss.warnings().isEmpty(), "entity " + kind);
            check(BuiltInRegistries.ITEM.getOptional(Petalweaver.id(kind.trophy())).isPresent(), "trophy " + kind);
            check(goal(server, kind.advancement()), "victory " + kind);
        }
        check(goal(server, "nine_guardians") && goal(server, "blossom_cut")
                && goal(server, "blossom_focus") && goal(server, "blossom_cast")
                && goal(server, "blossom_relay"), "optional dependency blocked a shared goal");
        boolean guns = ModList.get().isLoaded("tacz");
        for (var key : Petalweaver.all()) check(goal(server, key.getPath()) == guns, "gun tier " + key);
        for (var name : List.of("petal_bench", "petal_charge", "petal_reload", "petal_hit"))
            check(goal(server, name) == guns, "gun goal " + name);
        for (var name : List.of("blossom_gun", "petal_charge"))
            check(server.getRecipeManager().byKey(Petalweaver.id("arsenal/" + name)).isPresent() == guns,
                    "optional recipe " + name);
        verifyFootprints();
        System.out.println("GUARDIAN_SERVER_PASS worlds=4/3/2 entities=9 rewards=9 goals=9+1 optional=21+2 tacz=" + guns);
    }

    private static boolean goal(MinecraftServer server, String key) {
        return server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + key)) != null;
    }

    private static void verifyFootprints() {
        var origin = new Vec3(29000002.25, 66, -29000001.5);
        var direction = new Vec3(.6, 0, -.8);
        var offset = new Vec3(.8, 0, .6);
        var zones = List.<GuardianZone>of(new GuardianZone.Circle(origin, 2.8, 7.5),
                new GuardianZone.Fan(origin, direction, 10, Math.toRadians(65)),
                new GuardianZone.Lane(origin, origin.add(offset.scale(4)), direction, 12, .95));
        var decoded = GuardianZone.decode(GuardianZone.encode(zones));
        check(GuardianZone.decode(GuardianZone.encode(List.of())).isEmpty(), "clear warnings");
        for (var set : List.of(zones, decoded)) {
            check(set.size() == 3 && !set.get(0).contains(origin) && set.get(0).contains(origin.add(offset.scale(4)))
                    && !set.get(0).contains(origin.add(offset.scale(8))), "safe center");
            check(set.get(1).contains(origin.add(direction.scale(8))) && !set.get(1).contains(origin.add(offset.scale(4)))
                    && !set.get(1).contains(origin.subtract(direction)), "cone facing");
            var inside = origin.add(direction.scale(6)).add(offset.scale(4));
            check(set.get(2).contains(inside) && !set.get(2).contains(inside.add(offset))
                    && !set.get(2).contains(inside.add(direction.scale(7))), "offset lane");
        }
    }

    private static void check(boolean value, String label) {
        if (!value) throw new IllegalStateException("Guardian server fixture: " + label);
    }
}
