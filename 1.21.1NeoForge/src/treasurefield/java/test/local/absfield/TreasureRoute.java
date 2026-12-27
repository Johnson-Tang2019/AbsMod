package test.local.absfield;

import static test.local.absfield.TreasureField.check;
import static test.local.absfield.TreasureField.server;
import static test.local.absfield.TreasureSites.item;

import com.abyssredemption.absmod.client.CatJournalScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;
import org.lwjgl.glfw.GLFW;

/** Issue actual menu clicks. The fixture can move between stops, never a client-supplied chest coordinate. */
final class TreasureRoute {
    private static final int[] ORDER = {0, 2, 4, 1, 3, 5};
    private static final int[] ANSWERS = {1, 0, 2, 1, 2, 0};
    private static final String[] SAMPLES = {"dawn_opal", "ember_silver_ingot", "star_tide_crystal"};
    private final TreasureField run;
    private final boolean quick = Boolean.getBoolean("absmod.treasureQuick");
    private TreasureProof proof;

    TreasureRoute(TreasureField run) { this.run = run; }

    void schedule(boolean reopen, boolean imported) {
        proof = new TreasureProof(reopen);
        if (!reopen) run.step("controlled gear", 20, TreasureRitual::base);
        run.step("attach", 0, p -> proof.start(p, ORDER, quick));
        run.slot(0);
        open();
        if (reopen) {
            page("restore", "title", "current");
            if (!quick) endings("restore-");
            else {
                click(5);
                page("restore-branch", null, "stage.hunt");
            }
            close();
            run.step("no replay", 3, p -> proof.state(p, "noReplay"));
            return;
        }
        page("start", "title", "current");
        click(6);
        page("rules", "rules", "rule.tip");
        click(5);
        run.step("read only", 0, p -> {
            check(!p.getPersistentData().getCompound("PlayerPersisted").contains("absmod:treasure_hunt"),
                    "Read-only screen created journal");
            proof.state(p, "readOnly");
        });
        for (int index : ORDER) route(index, imported);
        if (!quick) endings("");
        close();
        run.step("save", 5, p -> proof.state(p, "saved"));
    }

    private void endings(String prefix) {
        click(3);
        page(prefix + "three", "story.volumes.title", "title");
        click(6);
        click(4);
        page(prefix + "six", "story.all.title", "title");
    }

    private void open() {
        run.act("face air", 5, mc -> {
            mc.player.setYRot(180);
            mc.player.setXRot(-40);
        });
        run.until("ready", mc -> mc.player.onGround() && mc.player.getMainHandItem().is(item("field_guide"))
                && mc.player.getOffhandItem().is(Items.SPYGLASS) && !mc.player.isShiftKeyDown()
                && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS);
        run.act("journal", 4, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("journal open", mc -> mc.screen instanceof CatJournalScreen);
    }

    private static CatJournalScreen panel(Minecraft mc) {
        check(mc.screen instanceof CatJournalScreen, "Expected treasure journal");
        return (CatJournalScreen) mc.screen;
    }

    private void click(int id) {
        run.act("click " + id, 5, mc -> {
            var screen = panel(mc);
            int x = screen.getGuiLeft() + (id < 5 ? 67 : 55 + (id - 5) * 97);
            int y = screen.getGuiTop() + (id < 5 ? 50 + id * 24 : 173);
            check(screen.mouseClicked(x, y, 0), "Inactive action " + id + " " + screen.getTitle().getString());
            screen.mouseReleased(x, y, 0);
        });
    }

    private void close() {
        run.act("escape", 4, mc -> panel(mc).keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("closed", mc -> mc.screen == null);
    }

    private static void key(Component component, String suffix) {
        check(component.getContents() instanceof TranslatableContents value && value.getKey().equals("treasure.absmod." + suffix)
                && !component.getString().isBlank(), "Wrong text " + suffix + " " + component);
    }

    private void page(String name, String title, String status) {
        // Rendering can outpace the integrated server. Wait for its page, never send another click.
        run.until("receive " + name, mc -> {
            var rows = panel(mc).getTitle().getSiblings();
            return rows.size() >= 3 && rows.get(1).getContents() instanceof TranslatableContents text
                    && text.getKey().equals("treasure.absmod." + status)
                    && (title == null || rows.get(0).getContents() instanceof TranslatableContents head
                            && head.getKey().equals("treasure.absmod." + title));
        });
        run.act("read " + name, 1, mc -> {
            var data = panel(mc).getTitle();
            var parts = data.getSiblings();
            if (title != null) key(parts.get(0), title);
            key(parts.get(1), status);
            check(!data.getString().contains(".absmod.") && parts.get(2).getSiblings().size() >= 3,
                    "Missing text " + name);
            System.out.println("TREASURE_PAGE " + name + " status=" + status + " label=" + parts.get(0).getString());
        });
        run.photo(name);
    }

    private void record(int index, String stage) {
        run.step(stage + " " + index, 0, p -> proof.record(p, index, stage));
    }

    private void denied(int index, String reason) {
        run.step("stable " + reason, 0, p -> proof.state(p, reason + index));
    }

    private void route(int index, boolean imported) {
        var site = new TreasureSites(index);
        String id = TreasureSites.site(index).getSerializedName();
        int volume = index / 2;
        int answer = ANSWERS[index];
        click(volume);
        click(index % 2);
        record(index, "select");
        page("riddle-" + index, "leaf." + id, "stage.riddle");
        click((answer + 1) % 3);
        page("clue-" + index, "leaf." + id, "wrong_site");
        denied(index, "wrongSite");
        click(answer);
        record(index, "riddle");
        page("directions-" + index, null, "stage.trace");
        run.step("real but unrelated chest", 0, TreasureRitual::decoy);
        click(0);
        denied(index, "decoy");
        page("fake-" + index, null, "too_far");
        close();
        open();
        click(5);
        run.step("visit " + id, 10, p -> {
            site.inspect(p, false, imported);
            site.locate(p);
        });
        run.until("outside three blocks", mc -> server(mc, p -> site.standing(p, false)));
        click(0);
        denied(index, "outside");
        page("far-" + index, null, "too_far");
        run.step("approach", 6, site::approach);
        run.until("exactly three blocks", mc -> server(mc, p -> site.standing(p, true)));
        click(0);
        record(index, "trace");
        run.step("original state", 1, site::unchanged);
        page("seal-" + index, null, "stage.attune");
        click((volume + 2) % 3);
        denied(index, "wrongOre");
        page("wrong-" + index, null, "wrong_ore");
        click(volume);
        denied(index, "missing");
        page("missing-" + index, null, "missing_ore");

        close();
        run.photo("site-" + index);
        run.step("collect three guaranteed materials", 5, p -> {
            site.unchanged(p);
            if (index > 1) site.collect(p);
            var sample = item(SAMPLES[volume]);
            var inv = p.getInventory();
            check(inv.countItem(sample) == 0, "Already has sample");
            if (!inv.getItem(8).isEmpty()) {
                int free = inv.getFreeSlot();
                check(free >= 0, "No room for trial sample");
                inv.setItem(free, inv.removeItemNoUpdate(8));
            }
            inv.setItem(8, sample.getDefaultInstance());
            TreasureRitual.camp(p);
            p.inventoryMenu.broadcastFullState();
        });
        open();
        click(5);
        click(volume);
        record(index, "attune");
        page("hunt-" + index, null, "stage.hunt");
        click(7);
        page("notes-" + index, "notes", "stage.hunt");
        click(5);
        close();
        run.step("sample counted, not taken", 0, p -> {
            var sample = item(SAMPLES[volume]);
            var inv = p.getInventory();
            check(inv.getItem(8).is(sample) && inv.countItem(sample) == 1, "Consumed or duplicated sample");
            // Withdraw the supplied material only after checking it survived the completed action.
            inv.removeItemNoUpdate(8);
            p.inventoryMenu.broadcastFullState();
            System.out.println("TREASURE_SAMPLE index=" + index + " id=" + SAMPLES[volume] + " remaining=1");
        });
        if (!quick || index == 0) {
            new TreasureRitual(run, index).challenge();
            record(index, "clear");
            open();
            click(5);
            page("story-" + index, "story." + id + ".title", "title");
            click(6);
        } else open();
    }
}
