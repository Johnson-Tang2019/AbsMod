package test.local.absfield;

import static test.local.absfield.PlannerField.capture;
import static test.local.absfield.PlannerField.check;
import static test.local.absfield.PlannerField.item;
import static test.local.absfield.PlannerField.server;

import com.abyssredemption.absmod.client.JourneyPinHud;
import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyPlan.Selection;
import com.abyssredemption.absmod.growth.SupplyReview;
import com.abyssredemption.absmod.growth.SupplyReview.Action;
import com.abyssredemption.absmod.growth.SupplyReview.Kind;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths.Path;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.network.JourneyPinPayload;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Real list clicks and packets with controlled weapon samples in PlannerField's fresh private world. */
final class SupplyReviewProbe {
    private static final Selection BLADE = new Selection(new Path(Role.BLADE, BladeRoute.NORMAL, 1), false, 2);
    private static final Selection NEXT = new Selection(new Path(Role.BLADE, BladeRoute.NORMAL, 2), false, 3);
    private static final Selection CONVERT = new Selection(new Path(Role.BOW, BladeRoute.NORMAL, 1), true, 3);
    private static final Selection DARK = new Selection(new Path(Role.BOW, BladeRoute.DARK, 1), false, 3);
    private List<ItemStack> original;
    private ItemStack offhand;
    private int width, stale, payment;

    private void remember(ServerPlayer p) {
        original = p.getInventory().items.stream().map(ItemStack::copy).toList();
        offhand = p.getOffhandItem().copy();
        p.containerMenu.broadcastChanges();
    }

    private SupplyPlan.Snapshot verify(ServerPlayer p, Selection expected) {
        for (int i = 0; i < original.size(); ++i)
            check(ItemStack.matches(original.get(i), p.getInventory().getItem(i)), "changed slot " + i);
        check(p.experienceLevel == 12 && ItemStack.matches(offhand, p.getOffhandItem()), "expense");
        check(p.containerMenu.getCarried().isEmpty(), "carried stack");
        if (p.containerMenu instanceof TemperingMenu m) check(!m.done(), "purchased");
        var snapshot = SupplyPlan.snapshot(p);
        check(expected.equals(snapshot.selection()), "unexpected saved goal " + snapshot.selection());
        var entry = p.server.getAdvancements().get(Petalweaver.id("progression/tempering/plan"));
        check(entry != null && !p.getAdvancements().getOrStartProgress(entry).isDone(), "personal 4C");
        var file = ServerQuestFile.INSTANCE;
        var quest = file.getQuest(0x56D0715C1100004CL);
        check(quest != null && !file.getTeamData(p).orElseThrow().isCompleted(quest), "team 4C");
        return snapshot;
    }

    private void open(ServerPlayer p, boolean workshop) {
        check(p.containerMenu == p.inventoryMenu, "menu stayed open");
        p.setItemInHand(InteractionHand.MAIN_HAND, item(workshop ? "resonance_heart" : "field_guide"));
        p.setItemInHand(InteractionHand.OFF_HAND, workshop ? ItemStack.EMPTY : new ItemStack(Items.AMETHYST_SHARD));
        remember(p);
        p.setShiftKeyDown(workshop);
        p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        p.setShiftKeyDown(false);
    }

    private static void pick(Minecraft mc, int x, int y) {
        var ui = (AbstractContainerScreen<?>) mc.screen;
        int mx = ui.getGuiLeft() + x, my = ui.getGuiTop() + y;
        check(ui.mouseClicked(mx, my, 0), "missed " + x + "," + y);
        ui.mouseReleased(mx, my, 0);
    }

    private void frame(Minecraft mc, String name) {
        check(mc.getWindow().getGuiScaledWidth() == width
                && mc.getWindow().getGuiScaledHeight() == (width == 320 ? 240 : 272), "viewport");
        capture(mc, width + "-" + name);
        System.out.println("FIELD_RESULT review=" + width + "-" + name + " lang=" + mc.getLanguageManager().getSelected());
    }

    private static Object read(Class<?> type, String name, Object instance) {
        try {
            var member = type.getDeclaredField(name);
            member.setAccessible(true);
            return member.get(instance);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private void list(Minecraft mc, Kind kind, String name) {
        var ui = (SupplyPlanScreen) mc.screen;
        var review = (SupplyReview) read(SupplyPlanScreen.class, "review", ui);
        check(review.kind() == kind && BLADE.equals(ui.getMenu().snapshot().selection()), "old bill " + review);
        server(mc, p -> check(SupplyReview.inspect(verify(p, BLADE), p.getInventory()).kind() == kind, "server hint"));
        frame(mc, name);
    }

    private void preview(Minecraft mc, Selection old, Selection proposed, String name) {
        check(proposed.equals(((TemperingScreen) mc.screen).getMenu().reviewed()), "client preview");
        server(mc, p -> {
            verify(p, old);
            var m = (TemperingMenu) p.containerMenu;
            check(proposed.equals(m.reviewed()) && proposed.equals(m.continuation()), "server preview");
            stale = m.reviewAction(Action.REPLACE);
            for (int id : new int[]{m.clearSupplyAction(), m.planAction(false, 0), m.planAction(false, 3),
                    m.supplyAction(false, 3), m.reserveAction(1), m.action(false, 1), m.reviewAction(Action.PREVIEW)})
                check(!m.clickMenuButton(p, id), "unrelated action in preview " + id);
            verify(p, old);
        });
        frame(mc, name);
    }

    boolean step(Minecraft mc, int tick, boolean compact) {
        width = compact ? 320 : 440;
        switch (tick) {
            case 1 -> server(mc, p -> {
                var bag = p.getInventory();
                bag.clearContent();
                bag.selected = 0;
                bag.setItem(1, item("meow_blade"));
                bag.setItem(9, new ItemStack(Items.PINK_PETALS, 2));
                bag.setItem(10, new ItemStack(Items.AMETHYST_SHARD, 4));
                p.setExperienceLevels(12);
                open(p, true);
            });
            case 18 -> {
                pick(mc, 270, 73);
                pick(mc, 50, 198);
                pick(mc, 126, 199);
            }
            case 32 -> {
                server(mc, p -> verify(p, BLADE));
                pick(mc, 233, 198);
            }
            case 46 -> server(mc, p -> {
                verify(p, BLADE);
                var blade = item("meow_blade_stage_2");
                blade.set(WeaponMastery.COMPONENT, new WeaponMastery.Record(UUID.randomUUID(),
                        new WeaponMastery.Progress(4, 4, 0, 0)));
                p.getInventory().setItem(1, blade);
                remember(p);
            });
            case 85 -> {
                var hud = (JourneyPinPayload) read(JourneyPinHud.class, "current", null);
                var expected = new SupplyReview(Kind.REACHED, 2).hint().getString();
                check(hud != null && hud.page() == -2 && expected.equals(hud.hint().getString()), "HUD " + hud);
                frame(mc, "01-hud");
                server(mc, p -> {
                    verify(p, BLADE);
                    open(p, false);
                });
            }
            case 101 -> {
                list(mc, Kind.REACHED, "02-reached");
                server(mc, p -> {
                    p.getInventory().setItem(2, item("meow_blade"));
                    remember(p);
                });
            }
            case 115 -> {
                list(mc, Kind.MULTIPLE, "03-multiple");
                pick(mc, 233, 198);
            }
            case 129 -> server(mc, p -> {
                verify(p, BLADE);
                open(p, true);
            });
            case 145 -> {
                server(mc, p -> {
                    verify(p, BLADE);
                    var m = (TemperingMenu) p.containerMenu;
                    check(m.position() == 1 && m.goalReached() && NEXT.equals(m.continuation()), "selected blade");
                    check(m.check(false, 1) == TemperingMenu.State.READY, "payment unavailable");
                    payment = m.action(false, 1);
                    check(!m.clickMenuButton(p, m.reviewAction(Action.REPLACE)), "skipped preview");
                });
                pick(mc, 270, 73);
            }
            case 151 -> {
                frame(mc, "04-next");
                pick(mc, 215, 97);
                pick(mc, 215, 97);
            }
            case 166 -> {
                preview(mc, BLADE, NEXT, "05-cancel");
                pick(mc, 50, 198);
            }
            case 180 -> {
                server(mc, p -> {
                    var m = (TemperingMenu) p.containerMenu;
                    check(m.reviewed() == null && !m.clickMenuButton(p, stale) && !m.clickMenuButton(p, payment),
                            "stale action after cancel");
                    verify(p, BLADE);
                });
                pick(mc, 215, 97);
            }
            case 194 -> {
                preview(mc, BLADE, NEXT, "06-before-swap");
                server(mc, p -> {
                    var m = (TemperingMenu) p.containerMenu;
                    p.getInventory().setItem(1, m.weapon().copy());
                    check(!m.clickMenuButton(p, stale) && m.reviewed() == null, "substitute accepted");
                    m.broadcastChanges();
                    verify(p, BLADE);
                });
            }
            case 208 -> {
                frame(mc, "07-stale");
                pick(mc, 278, 43);
            }
            case 222 -> {
                var m = ((TemperingScreen) mc.screen).getMenu();
                check(m.position() == 2 && m.continuation() == null, "same-tier shortcut");
                pick(mc, 18, 43);
            }
            case 236 -> pick(mc, 215, 97);
            case 250 -> {
                preview(mc, BLADE, NEXT, "08-preview");
                pick(mc, 126, 199);
                pick(mc, 126, 199);
            }
            case 264 -> {
                server(mc, p -> {
                    var m = (TemperingMenu) p.containerMenu;
                    check(m.continuation() == null && !m.clickMenuButton(p, stale), "replayed confirmation");
                    var bill = verify(p, NEXT);
                    check(bill.requiredBond() == 25 && bill.lines().equals(List.of(
                            new SupplyPlan.Line(Items.DIAMOND, 2, 0), new SupplyPlan.Line(Items.LAPIS_LAZULI, 16, 0))),
                            "paid rows remained " + bill.lines());
                });
                frame(mc, "09-saved");
                pick(mc, 233, 198);
            }
            case 278 -> server(mc, p -> {
                verify(p, NEXT);
                p.getInventory().setItem(1, item("blossom_bow"));
                p.getInventory().setItem(2, ItemStack.EMPTY);
                open(p, true);
            });
            case 294 -> {
                pick(mc, 270, 73);
                pick(mc, 41, 165);
                pick(mc, 50, 198);
                pick(mc, 106, 97);
                pick(mc, 106, 97);
                pick(mc, 126, 199);
            }
            case 308 -> {
                server(mc, p -> check(verify(p, CONVERT).lines().stream()
                        .anyMatch(line -> line.item() == Items.CRYING_OBSIDIAN), "missing conversion"));
                pick(mc, 233, 198);
            }
            case 322 -> server(mc, p -> {
                verify(p, CONVERT);
                p.getInventory().setItem(1, item("dark_blossom_bow"));
                p.getInventory().setItem(2, item("blossom_bow_stage_2"));
                open(p, true);
            });
            case 338 -> {
                server(mc, p -> check(SupplyReview.inspect(verify(p, CONVERT), p.getInventory()).kind() == Kind.PARTIAL,
                        "wrong conversion hint"));
                pick(mc, 270, 73);
            }
            case 345 -> {
                frame(mc, "10-resume");
                pick(mc, 278, 43);
            }
            case 359 -> {
                server(mc, p -> {
                    var m = (TemperingMenu) p.containerMenu;
                    check(m.position() == 2 && m.continuation() == null
                            && !m.clickMenuButton(p, m.reviewAction(Action.PREVIEW)), "ordinary bow as dark");
                    verify(p, CONVERT);
                });
                frame(mc, "11-other-route");
                pick(mc, 18, 43);
            }
            case 373 -> pick(mc, 215, 97);
            case 387 -> {
                preview(mc, CONVERT, DARK, "12-remaining");
                pick(mc, 126, 199);
            }
            case 401 -> {
                server(mc, p -> check(verify(p, DARK).lines().stream()
                        .noneMatch(line -> line.item() == Items.CRYING_OBSIDIAN), "double conversion"));
                frame(mc, "13-dark");
                pick(mc, 233, 198);
            }
            case 417 -> {
                check(mc.screen == null, "workshop stayed open");
                server(mc, p -> {
                    check(p.containerMenu == p.inventoryMenu, "server menu stayed open");
                    verify(p, DARK);
                });
                System.out.println("FIELD_PASS supply_review frames=13 next=1 partial=1 paid=0 quest=0");
                mc.stop();
                return true;
            }
        }
        return false;
    }
}
