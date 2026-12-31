package test.local.absfield;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

/** Continue only a closed, previously paid stage II survival run. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class ThirdField extends SurvivalField {
    public ThirdField() {
        super("build/season54/third");
        if (Boolean.getBoolean("absmod.upgrade53")
                || "gather".equals(System.getProperty("absmod.journey"))) {
            throw new IllegalArgumentException("This campaign must continue a closed world");
        }
    }

    @Override
    void schedule(Journey j) {
        String part = Journey.part;
        switch (part) {
            case "cave" -> new ThirdCave(j).schedule();
            case "coast" -> new ThirdCoast(j).schedule();
            case "shore" -> new ThirdShore(j).schedule();
            case "book" -> new ThirdBook(j).schedule();
            case "plan" -> new ThirdPlan(j).schedule();
            case "bondBath", "bondDay", "bondWalk" -> new ThirdCompany(j).schedule(part);
            case "blockThird", "buyThird", "reloadThird" -> {
                new ThirdWorkshop(j).schedule(part);
                if (part.equals("blockThird")) {
                    j.action(
                            () -> {
                                j.hands.travel(
                                        Journey.POOL.south().above(),
                                        Vec3.atCenterOf(Journey.POOL));
                                j.until = j.now + 15;
                            });
                }
                if (part.equals("buyThird")) new ThirdPlan(j).review();
            }
            default -> throw new IllegalArgumentException(part);
        }
    }

    @Override
    void control(Minecraft client) {
        ThirdShore.control(client);
        ThirdCompany.control(client);
        ThirdBook.control(client);
    }
}
