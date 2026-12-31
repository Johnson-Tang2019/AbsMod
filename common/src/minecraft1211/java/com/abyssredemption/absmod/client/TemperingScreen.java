package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.ReserveArts;
import com.abyssredemption.absmod.growth.SupplyPlan.Line;
import com.abyssredemption.absmod.growth.SupplyPlan.Selection;
import com.abyssredemption.absmod.growth.SupplyReview.Action;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.UpgradePlan;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.spirit.ResonanceMenu.Cost;
import com.abyssredemption.absmod.survey.Homecoming;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Server-authoritative inventory inspector. The real equipment stays in its original slot. */
public final class TemperingScreen extends MaterialGuideScreen<TemperingMenu> {
    private static final int INK = 0xFF552039, PLUM = 0xFF873A62, ROSE = 0xFFBB527E;
    private static final int PAPER = 0xFFFFF6F8, RIM = 0xFFE5AEC4, TINT = 0xFFFFE3EB;
    private static final int OK = 0xFF20665B, NEED = 0xFFA32F46;
    private final Choice[] arts = new Choice[3];
    private final Choice[] tabs = new Choice[3];
    private Choice confirm, previous, next, swap, soft, reserve;
    private int previousTab;
    private Choice planner, lower, higher, last, step, sum, keep, remove, resume;
    private Selection review;
    private int previewAction = -1, backAction = -1;
    private int keepAction = -1, removeAction = -1;
    private boolean supplyWritable;
    private UpgradePlan plan;
    private boolean cumulative;
    private List<Component> hint;
    private int tab, art = 1, lastVersion = -1;
    private boolean convert;
    private ItemStack hoveredStack = ItemStack.EMPTY;

    public TemperingScreen(TemperingMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 296;
        imageHeight = 220;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("mastery.absmod." + key, args);
    }

    @Override protected void init() {
        super.init();
        if (initMaterialGuide()) return;
        previous = add(10, 34, 17, 19, Component.literal("<"), b -> send(TemperingMenu.PREVIOUS));
        next = add(269, 34, 17, 19, Component.literal(">"), b -> send(TemperingMenu.NEXT));
        soft = add(192, 4, 94, 16, Component.empty(), b -> CombatVisuals.toggleSoft());
        for (int i = 0; i < 3; i++) {
            int index = i;
            tabs[i] = add(10 + i * 93, 65, 90, 18, text("tab." + i), b -> {
                if (tab == 3) art = Math.max(1, WeaponMastery.read(menu.weapon()).art());
                tab = index;
                plan = null;
                convert = false;
                update();
            });
            arts[i] = add(14 + i * 90, 92, 87, 20, text("art." + (i + 1)), b -> {
                art = index + 1;
                update();
            });
        }
        swap = add(14, 154, 100, 19, text("convert"), b -> {
            convert = !convert;
            update();
        });
        planner = add(12, 189, 76, 20, Component.empty(), b -> {
            if (review != null) {
                sendReview(Action.BACK, backAction);
                return;
            }
            if (plan == null) {
                var path = WeaponPaths.identify(menu.weapon());
                if (path == null || !path.reaches(convert, path.firstTarget(convert))) return;
                plan = new UpgradePlan(path, convert, path.firstTarget(convert));
                cumulative = false;
                send(menu.planAction(convert, 0));
            } else plan = null;
            update();
        });
        resume = add(149, 89, 132, 17, Component.empty(), b -> sendReview(Action.PREVIEW, previewAction));
        resume.setTooltip(Tooltip.create(SupplyPlanScreen.text("resume_tip")));
        lower = add(14, 89, 16, 17, Component.literal("<"), b -> target(plan.target() - 1));
        higher = add(98, 89, 16, 17, Component.literal(">"), b -> target(plan.target() + 1));
        last = add(118, 89, 51, 17, text("plan.last"), b -> target(plan.lastTier()));
        step = add(173, 89, 50, 17, text("plan.step"), b -> showTotal(false));
        sum = add(226, 89, 55, 17, text("plan.sum"), b -> showTotal(true));
        keep = add(94, 189, 64, 20, Component.empty(), b -> changeList(false));
        remove = add(160, 189, 22, 20, SupplyPlanScreen.text("drop"), b -> changeList(true));
        supplyTips(menu.writableSupplyPlan());
        reserve = add(12, 189, 72, 20, ReservePage.text("open"), b -> {
            if (tab == 3) {
                tab = previousTab;
                art = Math.max(1, WeaponMastery.read(menu.weapon()).art());
            } else {
                previousTab = tab;
                tab = 3;
                art = ReservePage.preferred(menu.weapon());
            }
            update();
        });
        reserve.setTooltip(Tooltip.create(ReservePage.text("rule")));
        confirm = add(188, 189, 96, 20, Component.empty(), b -> {
            if (menu.done() || tab == 2 || menu.weapon().isEmpty()) onClose();
            else if (tab == 3) {
                if (lastVersion == menu.version() && menu.reserveCheck(art) == ReserveArts.State.READY)
                    send(menu.reserveAction(art));
            } else if (menu.check(tab == 1, art) == TemperingMenu.State.READY) send(menu.action(tab == 1, art));
        });
        update();
    }

    private void supplyTips(boolean writable) {
        supplyWritable = writable;
        keep.setTooltip(Tooltip.create(writable ? Component.empty().append(SupplyPlanScreen.text("total_tip"))
                .append("\n").append(SupplyPlanScreen.text("read_tip")) : SupplyPlanScreen.text("locked")));
        remove.setTooltip(Tooltip.create(SupplyPlanScreen.text(writable ? "clear_tip" : "locked")));
    }

    // Selection and deletion have different controls. A repeated click can never toggle or temper.
    private void changeList(boolean clear) {
        if (plan == null || tab != 2 || menu.done() || lastVersion != menu.version()
                || !menu.writableSupplyPlan() || minecraft.player == null || minecraft.player.containerMenu != menu)
            return;
        if (review != null) {
            if (!clear && review.equals(menu.continuation())) sendReview(Action.REPLACE, keepAction);
        } else if (clear) {
            if (removeAction >= 0 && menu.hasSupplyPlan() && removeAction == menu.clearSupplyAction()) send(removeAction);
        } else if (keepAction >= 0 && !menu.tracks(convert, plan.target())
                && keepAction == menu.supplyAction(convert, plan.target())) {
            send(keepAction);
        }
    }

    private void sendReview(Action action, int request) {
        if (request >= 0 && request == menu.reviewAction(action) && lastVersion == menu.version()
                && Objects.equals(review, menu.reviewed()) && tab == 2 && !menu.done() && !readingMaterial()
                && minecraft.screen == this && minecraft.player != null && minecraft.player.containerMenu == menu)
            send(request);
    }

    private void target(int tier) {
        if (!plan.source().reaches(convert, tier)) return;
        plan = new UpgradePlan(plan.source(), convert, tier);
        showTotal(cumulative && plan.steps() > 1);
    }

    private void showTotal(boolean value) {
        cumulative = value;
        if (cumulative) send(menu.planAction(convert, plan.target()));
        update();
    }

    private void send(int button) {
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
    }

    private Choice add(int x, int y, int width, int height, Component label, Button.OnPress action) {
        return addRenderableWidget(new Choice(leftPos + x, topPos + y, width, height, label, action));
    }

    static Button button(int x, int y, int width, int height, Component label, Button.OnPress action) {
        return new Choice(x, y, width, height, label, action);
    }

    @Override protected void containerTick() {
        super.containerTick();
        if (!updateMaterialGuide()) update();
    }

    private void update() {
        var path = WeaponPaths.identify(menu.weapon());
        var progress = WeaponMastery.read(menu.weapon());
        if (lastVersion != menu.version()) {
            lastVersion = menu.version();
            plan = null;
            review = null;
            convert = false;
            art = tab == 3 ? ReservePage.preferred(menu.weapon()) : Math.max(1, progress.art());
            if (tab == 1 && progress.rank() == 0) tab = 0;
            if (tab == 0 && progress.rank() == WeaponPaths.MAX_RANK) tab = 1;
        }
        var offered = menu.reviewed();
        if (!Objects.equals(review, offered)) {
            review = offered;
            convert = false;
            cumulative = review != null;
            plan = review == null ? null : new UpgradePlan(review.source(), false, review.target());
            if (review != null) tab = 2;
            clearMaterialCells();
        }
        soft.setMessage(text(CombatVisuals.manualSoft() ? "soft" : CombatVisuals.conservative() ? "shader" : "auto"));
        next.active = previous.active = !menu.done() && (menu.weapons().size() > 1
                || menu.check(false, art) == TemperingMenu.State.CHANGED);
        boolean close = tab == 2 || path == null || menu.done();
        confirm.active = close || menu.check(tab == 1, art) == TemperingMenu.State.READY;
        confirm.setMessage(text(close ? "close" : tab == 1 ? "switch" : "confirm"));
        reserve.visible = !close;
        reserve.selected = tab == 3;
        reserve.setMessage(ReservePage.text(tab == 3 ? "back" : "open"));
        if (tab == 3 && !close) {
            confirm.active = menu.reserveCheck(art) == ReserveArts.State.READY;
            confirm.setMessage(ReservePage.text(ReserveArts.read(menu.weapon()).present() ? "refill" : "fit"));
        }
        for (int i = 0; i < 3; i++) {
            tabs[i].selected = i == tab;
            tabs[i].active = review == null && path != null && !menu.done() && (i != 1 || progress.rank() > 0);
            arts[i].selected = i + 1 == art;
            arts[i].visible = tab != 2 && path != null && !menu.done();
        }
        var state = menu.check(false, art);
        boolean stable = path != null && state != TemperingMenu.State.CHANGED
                && state != TemperingMenu.State.OWNER && state != TemperingMenu.State.BUSY;
        if (!stable || (plan != null && !plan.source().equals(path))) plan = null;
        if (!stable) convert = false;
        planner.visible = tab == 2 && stable && !path.terminal() && !menu.done();
        planner.setMessage(text(plan == null ? "plan.open" : "plan.back"));
        var proposal = planner.visible && plan == null && review == null ? menu.continuation() : null;
        resume.visible = proposal != null;
        previewAction = resume.visible ? menu.reviewAction(Action.PREVIEW) : -1;
        backAction = review == null ? -1 : menu.reviewAction(Action.BACK);
        if (proposal != null) resume.setMessage(SupplyPlanScreen.text(menu.goalReached() ? "next" : "resume",
                proposal.target()));
        lower.visible = higher.visible = last.visible = step.visible = sum.visible = plan != null && review == null;
        keep.visible = plan != null;
        remove.visible = plan != null && review == null;
        keepAction = removeAction = -1;
        if (plan != null) {
            boolean writable = menu.writableSupplyPlan();
            if (writable != supplyWritable) supplyTips(writable);
            boolean saved = menu.tracks(convert, plan.target());
            boolean existing = menu.hasSupplyPlan();
            keep.selected = saved;
            keep.active = writable && !saved;
            remove.active = writable && existing;
            if (keep.active) keepAction = review == null ? menu.supplyAction(convert, plan.target())
                    : menu.reviewAction(Action.REPLACE);
            if (remove.visible && remove.active) removeAction = menu.clearSupplyAction();
            keep.setMessage(SupplyPlanScreen.text(saved ? "kept" : existing ? "replace" : "keep"));
            lower.active = sum.active = plan.steps() > 1;
            higher.active = last.active = plan.hasNext();
            step.selected = !cumulative;
            sum.selected = cumulative;
        }
        swap.visible = tab == 2 && plan == null && path != null && path.canConvert();
        swap.setMessage(text(convert ? "forward" : "convert"));
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        if (materialBackground(graphics)) return;
        graphics.pose().pushPose();
        graphics.pose().translate(leftPos, topPos, 0);
        panel(graphics, 0, 0, imageWidth, imageHeight, PLUM, PAPER);
        graphics.fill(2, 2, imageWidth - 2, 23, 0xFFFFD1E1);
        graphics.fill(2, 23, imageWidth - 2, 24, RIM);
        panel(graphics, 9, 86, imageWidth - 18, 95, RIM, 0xFFFFFCFC);
        graphics.pose().popPose();
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (readingMaterial()) {
            super.render(graphics, mouseX, mouseY, partialTick);
            return;
        }
        // Slot and revision packets may arrive between the container tick and this frame.
        if (lastVersion != menu.version() || !Objects.equals(review, menu.reviewed())) update();
        hoveredStack = ItemStack.EMPTY;
        hint = null;
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hint != null && !hoveredStack.isEmpty())
            graphics.renderTooltip(font, hint, hoveredStack.getTooltipImage(), hoveredStack, mouseX, mouseY);
        else if (hint != null) graphics.renderComponentTooltip(font, hint, mouseX, mouseY);
        else if (!hoveredStack.isEmpty()) graphics.renderTooltip(font, hoveredStack, mouseX, mouseY);
        else if (sum.isHovered() && plan != null && !sum.active)
            graphics.renderTooltip(font, text(plan.hasNext() ? "plan.more" : "plan.single"), mouseX, mouseY);
        else if (soft.isHovered()) graphics.renderTooltip(font, text("soft_hint"), mouseX, mouseY);
        else if (tabs[1].isHovered() && WeaponMastery.read(menu.weapon()).rank() == 0)
            graphics.renderTooltip(font, text("change_locked"), mouseX, mouseY);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        if (materialLabels(g)) return;
        int mx = mouseX - leftPos, my = mouseY - topPos;
        var stack = menu.weapon();
        var path = WeaponPaths.identify(stack);
        g.drawString(font, title, 12, 8, INK, false);
        var weapons = menu.weapons();
        draw(g, text("index", Math.max(0, weapons.indexOf(menu.position()) + 1), weapons.size()), 104, 8, 81, PLUM);
        if (path == null) {
            draw(g, text("empty"), 33, 39, 231, INK);
            g.renderItem(new ItemStack(Items.AMETHYST_SHARD), 140, 101);
            lines(g, text("empty_detail"), 26, 131, 244, 3);
            return;
        }

        var p = WeaponMastery.read(stack);
        panel(g, 32, 29, 28, 28, RIM, 0xFFFFFFFF);
        g.renderItem(stack, 38, 35);
        if (inside(mx, my, 32, 29, 28, 28)) hoveredStack = stack;
        draw(g, stack.getHoverName(), 66, 31, 146, INK);
        draw(g, text(path.route() == BladeRoute.DARK ? "dark" : "ordinary", path.stage()), 217, 31, 48, PLUM);
        draw(g, text("summary", p.kills(), p.points(), p.rank(), text("art." + p.art())), 66, 46, 199, PLUM);

        if (tab == 3) {
            var icon = ReservePage.draw(g, font, menu, art, minecraft.player.getInventory());
            if (inside(mx, my, 17, 130, 18, 18)) hoveredStack = icon;
        } else if (menu.done()) {
            g.renderItem(new ItemStack(Items.AMETHYST_CLUSTER), 140, 98);
            centered(g, text("finished", p.rank(), text("art." + p.art())), 126, INK);
            centered(g, detail(p.art(), p.rank()), 143, OK);
            centered(g, text("cooldown"), 159, PLUM);
            draw(g, text("retained"), 13, 195, 170, PLUM);
        } else if (tab == 2) {
            if (plan != null) shoppingList(g, mx, my);
            else route(g, path, mx, my);
        } else {
            boolean change = tab == 1;
            int rank = Math.min(WeaponPaths.MAX_RANK, p.rank() + (change ? 0 : 1));
            draw(g, detail(art, rank), 15, 118, 266, INK);
            var state = menu.check(change, art);
            if (state == TemperingMenu.State.MAX) {
                centered(g, text("maximum"), 144, OK);
                centered(g, text("cooldown"), 162, PLUM);
            } else {
                var price = change ? WeaponPaths.changeArt() : WeaponPaths.price(rank);
                if (!change) {
                    g.fill(15, 131, 280, 135, TINT);
                    int full = Math.round(265 * Math.min(1F, p.points() / (float) price.points()));
                    g.fill(15, 131, 15 + full, 135, ROSE);
                }
                costs(g, price.items(), 141, mx, my);
                draw(g, change ? text("switch_hint") : text("needs", rank, p.points(), price.points(),
                        minecraft.player.experienceLevel, price.levels()), 16, 166, 264, PLUM);
            }
            var availability = text("state." + state.name().toLowerCase(Locale.ROOT));
            int color = state == TemperingMenu.State.READY ? OK : NEED;
            if (font.width(availability) <= 112) draw(g, availability, 89, 195, 96, color);
            else {
                int y = 190;
                for (var line : font.split(availability, 96)) {
                    if (y > 201) break;
                    g.drawString(font, line, 89, y, color, false);
                    y += 10;
                }
            }
            if (inside(mx, my, 87, 188, 99, 22)) hint = List.of(availability);
        }
    }

    private void route(GuiGraphics g, WeaponPaths.Path path, int mx, int my) {
        if (path.terminal()) {
            centered(g, text("cap", path.stage()), 111, OK);
            lines(g, text("cap_detail"), 20, 133, 255, 3);
        } else {
            boolean converting = convert && path.canConvert();
            var goal = converting ? text("convert_title") : text("step", path.stage(), path.stage() + 1);
            draw(g, goal, 16, 95, resume.visible ? 130 : 262, INK);
            var bill = path.next(converting);
            costs(g, bill, 111, mx, my);
            var role = path.role();
            if (role == Role.BLADE) {
                int bond = menu.affectionTenths() / 10;
                int need = path.requiredBond();
                draw(g, text("bond", bond, need), 16, 137, 123, bond >= need ? OK : NEED);
                if (path.needsMirror()) draw(g, text(menu.cleared() ? "mirror_ok" : "mirror"),
                        144, 137, 131, menu.cleared() ? OK : NEED);
                draw(g, text("source.blade"), 16, 155, 265, INK);
            } else {
                draw(g, text(role == Role.GUN ? "source.gun" : "source.smith"), 16, 137, 264, INK);
                if (path.canConvert()) draw(g, text("irreversible"), 119, 159, 161, NEED);
                else draw(g, text("retained"), 16, 156, 264, OK);
            }
        }
        if (planner.visible)
            draw(g, text("plan.preview"), 94, 195, 88, PLUM);
        else if (menu.check(false, art) == TemperingMenu.State.OWNER)
            draw(g, text("state.owner"), 13, 195, 170, NEED);
        else if (path.terminal() && menu.goalReached())
            draw(g, SupplyPlanScreen.text("hud.final", path.stage()), 13, 195, 170, OK);
        else draw(g, text("external"), 13, 195, 170, PLUM);
    }

    // Two rows fit all thirteen distinct materials of the longest default blade route.
    private void shoppingList(GuiGraphics g, int mx, int my) {
        var goal = text(plan.route() == BladeRoute.DARK ? "dark" : "ordinary", plan.target());
        if (review == null) fit(g, font, goal, 32, 93, 64, INK, true);
        else {
            var slot = menu.position() == Inventory.SLOT_OFFHAND
                    ? Component.translatable("homecoming.absmod.ui.offhand") : Homecoming.inventoryLabel(menu.position());
            centered(g, SupplyPlanScreen.text("preview", slot, plan.source().stage(), goal), 93, PLUM);
        }
        boolean includesTurn = plan.startsWithConversion() && (cumulative || plan.target() == 1);
        var bill = plan.costs(cumulative);
        int missing = plan.missingKinds(cumulative, menu::available);
        var scope = includesTurn ? text("plan.turn", cumulative ? plan.steps() : 1)
                : cumulative ? text("plan.steps", plan.steps()) : text("plan.link", plan.target() - 1, plan.target());
        draw(g, scope, 15, 110, 100, INK);
        draw(g, text("plan.legend", missing), 117, 110, 165, missing == 0 ? OK : NEED);

        int columns = bill.size() <= 3 ? bill.size() : (bill.size() + 1) / 2;
        int width = 270 / columns;
        for (int i = 0; i < bill.size(); ++i) {
            int x = 14 + i % columns * width;
            int y = (bill.size() <= 3 ? 130 : 121) + i / columns * 23;
            var cost = bill.get(i);
            int have = menu.available(cost.item());
            int gap = Math.max(0, cost.count() - have);
            int color = gap > 0 ? NEED : OK;
            panel(g, x, y, width - 2, 22, RIM, gap > 0 ? 0xFFFFEEF3 : 0xFFF0F9F5);
            g.renderItem(new ItemStack(cost.item()), x + 1, y + 3);
            var need = Component.literal("×" + cost.count());
            var shortfall = Component.literal(gap > 0 ? "-" + gap : "✓");
            if (columns <= 3) {
                draw(g, cost.item().getDescription(), x + 20, y + 2, width - 25, INK);
                draw(g, need, x + 20, y + 12, 20, INK);
                draw(g, shortfall, x + 44, y + 12, 20, color);
            } else {
                draw(g, need, x + 18, y + 2, width - 21, INK);
                draw(g, shortfall, x + 18, y + 12, width - 21, color);
            }
            materialCell(cost.item(), cost.count(), x, y, width - 2, 22);
            if (inside(mx, my, x, y, width - 2, 22))
                hint = materialHint(cost.item(), have, cost.count(), List.of(cost.item().getDescription()));
        }
        if (plan.source().role() == Role.BLADE) {
            int bond = menu.affectionTenths() / 10;
            draw(g, text("bond", bond, plan.requiredBond()), 15, 169, 119, bond >= plan.requiredBond() ? OK : NEED);
            if (plan.needsMirror()) draw(g, text(menu.cleared() ? "mirror_ok" : "mirror"), 135, 169, 146,
                    menu.cleared() ? OK : NEED);
            else draw(g, text("plan.threshold"), 135, 169, 146, PLUM);
        } else {
            draw(g, text(includesTurn ? "plan.warning" : plan.source().role() == Role.GUN
                    ? "plan.gun" : "plan.smith"), 15, 169, 266, includesTurn ? NEED : PLUM);
        }
    }

    private void costs(GuiGraphics g, List<Cost> costs, int y, int mx, int my) {
        if (costs.isEmpty()) return;
        int width = 270 / costs.size();
        for (int i = 0; i < costs.size(); i++) {
            int x = 14 + width * i;
            var cost = costs.get(i);
            var stack = new ItemStack(cost.item());
            int have = menu.available(cost.item());
            panel(g, x, y - 2, width - 4, 21, RIM, have >= cost.count() ? 0xFFFFF3F6 : TINT);
            g.renderItem(stack, x + 3, y);
            draw(g, Component.literal(have + " / " + cost.count()), x + 24, y + 4, width - 32,
                    have >= cost.count() ? OK : NEED);
            materialCell(cost.item(), cost.count(), x, y - 2, width - 4, 21);
            if (inside(mx, my, x, y - 2, width - 4, 21)) {
                hoveredStack = stack;
                if (stack.is(Items.ECHO_SHARD) && have < cost.count())
                    hint = materialHint(cost.item(), have, cost.count(), getTooltipFromItem(minecraft, stack));
            }
        }
    }

    @Override protected int materialVersion() {
        if (!Objects.equals(review, menu.reviewed())) return -1;
        return switch (menu.check(false, art)) {
            case CHANGED, OWNER, EMPTY, BUSY, FINISHED -> -1;
            default -> menu.version();
        };
    }

    @Override protected List<Line> materialBill(List<Cost> displayed) {
        return displayed.stream().map(c -> new Line(c.item(), c.count(), menu.available(c.item()))).toList();
    }

    @Override protected List<Integer> materialPages(Item item) {
        var path = tab == 2 ? WeaponPaths.identify(menu.weapon()) : null;
        if (path == null) return MaterialPages.forItem(item, null, false, 0);
        int target = plan == null ? path.firstTarget(convert) : plan.target();
        if (plan != null && !cumulative && plan.steps() > 1)
            path = new WeaponPaths.Path(path.role(), plan.route(), target - 1);
        return MaterialPages.forItem(item, path, convert, target);
    }

    /** Use the same sources in the workshop and the saved supply list. Keep item tooltips on direct costs. */
    static List<Component> materialHint(Item item, int have, int need, List<Component> title) {
        var lines = new ArrayList<>(title);
        lines.add(text("plan.counts", have, need, Math.max(0, need - have)));
        lines.add(text("plan.source." + BuiltInRegistries.ITEM.getKey(item).getPath()));
        if (item == Items.ECHO_SHARD && have < need) {
            lines.add(text("plan.echo.seals"));
            lines.add(text("plan.echo.guide"));
            lines.add(text("plan.echo.confirm"));
        }
        return lines;
    }

    private Component detail(int choice, int rank) {
        int number = switch (choice) {
            case 2 -> rank * 2 + 1;
            case 3 -> rank + 1;
            default -> rank;
        };
        return text("effect." + choice, number);
    }

    private static boolean inside(int mx, int my, int x, int y, int width, int height) {
        return mx >= x && my >= y && mx < x + width && my < y + height;
    }

    private void draw(GuiGraphics g, Component value, int x, int y, int width, int color) {
        fit(g, font, value, x, y, width, color, false);
    }

    private void centered(GuiGraphics g, Component value, int y, int color) {
        fit(g, font, value, 16, y, 264, color, true);
    }

    private void lines(GuiGraphics g, Component value, int x, int y, int width, int maxLines) {
        int line = 0;
        for (var part : font.split(value, width)) {
            if (line == maxLines) break;
            g.drawString(font, part, x, y + line++ * 11, PLUM, false);
        }
    }

    /** Keep a fitting label intact when float division rounds its final width up by one ULP. */
    public static float labelScale(int length, int width) {
        float scale = Math.clamp(width / (float) Math.max(1, length), .78F, 1F);
        return length * scale > width ? Math.max(.78F, Math.nextDown(scale)) : scale;
    }

    static void fit(GuiGraphics g, Font font, Component value, int x, int y, int width, int color, boolean center) {
        int length = font.width(value);
        float scale = labelScale(length, width);
        if (length * scale > width) {
            value = Component.literal(font.plainSubstrByWidth(value.getString(), (int) (width / scale) - font.width("…")) + "…");
            length = font.width(value);
        }
        g.pose().pushPose();
        g.pose().translate(center ? x + (width - length * scale) * .5F : x, y + (1F - scale) * 4, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, value, 0, 0, color, false);
        g.pose().popPose();
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h, int rim, int fill) {
        g.fill(x + 1, y, x + w - 1, y + h, rim);
        g.fill(x, y + 1, x + w, y + h - 1, rim);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private static final class Choice extends Button {
        private boolean selected;
        Choice(int x, int y, int w, int h, Component label, OnPress action) {
            super(x, y, w, h, label, action, DEFAULT_NARRATION);
        }

        @Override protected void renderWidget(GuiGraphics g, int mx, int my, float partialTick) {
            boolean hover = active && isHoveredOrFocused();
            int edge = hover || selected ? PLUM : RIM;
            int surface = selected ? PLUM : !active ? 0xFFF5ECF0 : hover ? 0xFFFFD1E2 : TINT;
            panel(g, getX(), getY(), width, height, edge, surface);
            fit(g, Minecraft.getInstance().font, getMessage(), getX() + 3, getY() + (height - 8) / 2,
                    width - 6, selected ? 0xFFFFFFFF : active ? INK : 0xFF937B85, true);
        }
    }
}
