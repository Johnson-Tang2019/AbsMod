package test.local.absfield;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

@Mod(value = "absfield", dist = Dist.CLIENT)
public final class EmptyField extends SurvivalField {
    public EmptyField() {
        super(
                Boolean.getBoolean("absmod.upgrade53")
                        ? "build/season53/empty-pack"
                        : "build/season52/empty-pack");
    }

    @Override
    void schedule(Journey journey) {
        journey.opening();
    }
}
