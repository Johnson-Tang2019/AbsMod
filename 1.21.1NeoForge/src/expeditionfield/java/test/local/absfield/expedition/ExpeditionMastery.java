package test.local.absfield.expedition;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Exercise the serialized component on the original weapon before the next assisted loadout. */
final class ExpeditionMastery {
    private ExpeditionMastery() {}

    static void check(ServerPlayer player, LivingEntity boss, ItemStack weapon, String encounter, String role) {
        if (!Boolean.getBoolean("absmod.fieldMastery")) return;
        var file = ServerQuestFile.INSTANCE;
        var team = file.getTeamData(player).orElseThrow();
        var data = ((CompoundTag) weapon.save(player.registryAccess())).getCompound("components")
                .getCompound("absmod:weapon_mastery");
        int kills = data.getInt("kills");
        int points = data.getInt("points");
        boolean counted = boss.getPersistentData().getBoolean("absmod:mastery_counted");
        boolean first = team.isCompleted(file.getQuest(0x56D0715C11000045L));
        boolean champion = team.isCompleted(file.getQuest(0x56D0715C1100004BL));
        System.out.println("FIELD_MASTERY boss=" + encounter + " role=" + role + " kills=" + kills
                + " points=" + points + " counted=" + counted + " first=" + first + " champion=" + champion);
        // A fresh item is provided before each encounter. Every regular kill gives one point,
        // so exactly one five-point award leaves a difference of four even when adds die first.
        if (!data.hasUUID("id") || kills < 1 || points - kills != 4 || !counted || !first || !champion) {
            throw new AssertionError("Expected exactly one boss credit on " + weapon + " during " + encounter);
        }
    }
}
