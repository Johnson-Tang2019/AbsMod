package test.local.absfield;

import static test.local.absfield.BladeField.*;

import net.minecraft.commands.CommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;

/** Read the production inspect command after combat ticks without sending chat or changing the action budget. */
final class BladeFieldInput implements CommandSource {
    private String result;

    void observe(MinecraftServer server, Scene scene) {
        if (scene != Scene.START && scene != Scene.FLOW) return;
        result = null;
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(this),
                "absmod combat inspect " + DUELIST);
        check(result != null && result.startsWith("tracing=true, held="), "missing combat state for " + scene);
        System.out.println("BLADE_INPUT " + scene + " tick=" + server.overworld().getGameTime() + " " + result);
    }

    @Override
    public void sendSystemMessage(Component message) {
        if (message.getContents() instanceof TranslatableContents parts
                && "commands.absmod.combat.inspect".equals(parts.getKey())) {
            check(result == null && parts.getArgs().length == 2, "unexpected combat state");
            result = String.valueOf(parts.getArgs()[1]);
        }
    }

    @Override public boolean acceptsSuccess() { return true; }
    @Override public boolean acceptsFailure() { return true; }
    @Override public boolean shouldInformAdmins() { return false; }
}
