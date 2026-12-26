package com.abyssredemption.absmod.client;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;

/** Client only. Do not link Iris on servers or assume that installing Iris enables a shader pack. */
public final class CombatVisuals {
    private static final BooleanSupplier SHADERS = shaderQuery();
    private static boolean manualSoft;

    private CombatVisuals() {}

    private static BooleanSupplier shaderQuery() {
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var iris = api.getMethod("getInstance").invoke(null);
            var active = MethodHandles.publicLookup().findVirtual(api, "isShaderPackInUse",
                    MethodType.methodType(boolean.class)).bindTo(iris);
            return () -> {
                try {
                    return (boolean) active.invokeExact();
                } catch (RuntimeException | LinkageError unavailable) {
                    return false;
                } catch (Throwable error) {
                    if (error instanceof Error fatal) throw fatal;
                    return false;
                }
            };
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return () -> false;
        }
    }

    public static boolean conservative() {
        return manualSoft || SHADERS.getAsBoolean();
    }

    public static boolean reduced() {
        return Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL;
    }

    public static boolean manualSoft() { return manualSoft; }

    public static void toggleSoft() { manualSoft = !manualSoft; }
}
