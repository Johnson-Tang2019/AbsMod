package test.local.absfield;

import static test.local.absfield.AnglingField.pickup;
import static test.local.absfield.AnglingField.slot;
import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;
import static test.local.absfield.TrayShore.item;

import com.abyssredemption.absmod.client.CatJournalScreen;
import com.abyssredemption.absmod.garden.SpringFishing;
import com.abyssredemption.absmod.garden.SpringSupper;

import dev.ftb.mods.ftbquests.quest.ServerQuestFile;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.UUID;

/**
 * One natural catch per serving. The fixture supplies drinks, hunger, seated cats and a control
 * fish.
 */
final class SupperField {
    private static final List<String> GOALS =
            List.of("meal", "tea", "cordial", "lantern", "cat", "menu");
    private static final List<String> TABS = List.of("book", "menu", "steps", "drinks", "guests");
    private final SpringTrayField run;
    private final AnglingField rod;
    private final Item tea = item("blossom_tea"),
            cordial = item("dew_cherry_cordial"),
            lamp = item("cherry_blossom_lantern");
    private final String chapter;
    private int startedAt, eaten, bottles, uses;
    private UUID guest;
    private int oldWindow;

    private SupperField(SpringTrayField run, String chapter) {
        this.run = run;
        this.chapter = chapter;
        rod = new AnglingField(run);
        NeoForge.EVENT_BUS.addListener(
                (ClientChatReceivedEvent.System event) -> {
                    if (event.getMessage().getContents() instanceof TranslatableContents content
                            && content.getKey().startsWith("supper.absmod.")) {
                        var mc = Minecraft.getInstance();
                        String line = event.getMessage().getString();
                        System.out.println(
                                "SUPPER_TEXT key="
                                        + content.getKey().substring(14)
                                        + " overlay="
                                        + event.isOverlay()
                                        + " width="
                                        + mc.font.width(line)
                                        + " available="
                                        + mc.getWindow().getGuiScaledWidth()
                                        + " text="
                                        + line);
                    }
                });
    }

    static void schedule(SpringTrayField run, String chapter) {
        var test = new SupperField(run, chapter);
        switch (chapter) {
            case "first" -> test.first();
            case "finish" -> test.finish();
            case "recheck" -> test.recheck();
            default -> throw new AssertionError("Unexpected chapter");
        }
        run.inspect(
                "end supper",
                6,
                p -> {
                    check(SpringSupper.status(p) == null, "Uncleared opportunity");
                    test.progress(
                            p,
                            chapter.equals("first") ? 3 : 63,
                            chapter.equals("first") ? 1 : 15,
                            "final");
                    System.out.println(
                            "SUPPER_PASS part="
                                    + chapter
                                    + " owner="
                                    + p.getUUID()
                                    + " fish="
                                    + p.getStats().getValue(Stats.CUSTOM.get(Stats.FISH_CAUGHT))
                                    + " uses="
                                    + test.uses
                                    + " bottles="
                                    + p.getInventory().countItem(Items.GLASS_BOTTLE)
                                    + " wear="
                                    + p.getInventory().getItem(0).getDamageValue());
                });
    }

    private void progress(ServerPlayer p, int mask, int menu, String stage) {
        var team = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        check(p.getUUID().equals(team.getTeamId()), "Expected private team");
        for (int i = 0; i < GOALS.size(); ++i) {
            boolean done = (mask & (1 << i)) != 0;
            long q = 0x56D0715C110000F1L + i, task = 0x56D0715C220000F1L + i;
            check(
                    SpringSupper.completed(p, GOALS.get(i)) == done,
                    "Personal " + GOALS.get(i) + " at " + stage);
            check(
                    team.getCompletedTime(q).isPresent() == done
                            && team.getProgress(task) == (done ? 1 : 0),
                    "FTB " + GOALS.get(i) + " at " + stage);
        }
        check(SpringSupper.combinations(p) == menu, "Wrong menu at " + stage);
        var status = SpringSupper.status(p);
        System.out.println(
                "SUPPER_STATE phase="
                        + stage
                        + " mask="
                        + mask
                        + " menu="
                        + menu
                        + " tick="
                        + p.level().getGameTime()
                        + " waiting="
                        + (status == null ? "none" : status.drink() ? "drink" : "fish")
                        + " bottles="
                        + p.getInventory().countItem(Items.GLASS_BOTTLE));
    }

    private static Cat seat(ServerPlayer p, double x, double z) {
        var cat = new Cat(EntityType.CAT, p.serverLevel());
        cat.setNoAi(true);
        cat.setPersistenceRequired();
        cat.moveTo(x, 100, z, 0, 0);
        cat.tame(p);
        cat.setOrderedToSit(true);
        cat.setInSittingPose(true);
        check(p.serverLevel().addFreshEntity(cat), "Cannot seat test cat");
        return cat;
    }

    private static void hold(Minecraft mc) {
        check(mc.screen == null && !mc.options.keyUse.isDown(), "Unexpected use");
        mc.options.keyUse.setDown(true);
        KeyMapping.click(mc.options.keyUse.getKey());
    }

    private void eat(int index, Item food, boolean stop, String tag) {
        if (index >= 0) run.select(index);
        else run.select(8);
        run.step(
                "look above shore",
                5,
                mc -> {
                    mc.player.setXRot(11);
                    mc.player.setYRot(31);
                });
        run.inspect(
                "prepare hunger " + tag,
                3,
                p -> {
                    var stack = index < 0 ? p.getOffhandItem() : p.getMainHandItem();
                    check(stack.is(food), "Unexpected serving " + tag + " " + stack);
                    if (index < 0) check(p.getMainHandItem().isEmpty(), "Off-hand use blocked");
                    p.getFoodData().setFoodLevel(9);
                    eaten = p.getInventory().countItem(food);
                    bottles = p.getInventory().countItem(Items.GLASS_BOTTLE);
                });
        run.step("hold " + tag, 6, SupperField::hold);
        run.until(
                "server eating " + tag,
                16,
                mc ->
                        server(
                                mc,
                                p -> {
                                    if (!p.isUsingItem() || !p.getUseItem().is(food)) return false;
                                    startedAt = p.tickCount;
                                    return true;
                                }));
        if (stop) {
            run.step("release early", 7, mc -> mc.options.keyUse.setDown(false));
        } else {
            run.until(
                    "finish " + tag,
                    60,
                    mc -> {
                        if (!server(mc, p -> p.getInventory().countItem(food) == eaten - 1))
                            return false;
                        mc.options.keyUse.setDown(false);
                        return true;
                    });
        }
        run.inspect(
                "account " + tag,
                6,
                p -> {
                    boolean drink = food == tea || food == cordial;
                    int left = p.getInventory().countItem(food),
                            after = p.getInventory().countItem(Items.GLASS_BOTTLE);
                    check(
                            !p.isUsingItem()
                                    && left == eaten - (stop ? 0 : 1)
                                    && after == bottles + ((drink && !stop) ? 1 : 0),
                            "Wrong meal payment " + tag + " left=" + left + " bottles=" + after);
                    if (!stop) ++uses;
                    System.out.println(
                            "SUPPER_USE tag="
                                    + tag
                                    + " food="
                                    + food
                                    + " stop="
                                    + stop
                                    + " ticks="
                                    + (p.tickCount - startedAt)
                                    + " before="
                                    + eaten
                                    + " after="
                                    + left
                                    + " glass="
                                    + (after - bottles)
                                    + " off="
                                    + (index < 0));
                });
    }

    private void cook(Item target, String name, boolean stacked) {
        rod.catchForDinner(target);
        run.step(
                "pick one raw fish",
                7,
                mc -> {
                    if (!mc.player.getInventory().getItem(8).isEmpty()) {
                        int empty = 12;
                        while (empty <= 33 && !mc.player.getInventory().getItem(empty).isEmpty())
                            ++empty;
                        check(empty <= 33, "Filled the test pack");
                        pickup(mc, 44, 0);
                        pickup(mc, empty, 0);
                    }
                    check(
                            mc.player.getOffhandItem().is(lamp)
                                    && mc.player.getInventory().getItem(35).isEmpty()
                                    && mc.player.getInventory().getItem(8).isEmpty(),
                            "Unclear place setting");
                    pickup(mc, 45, 0);
                    pickup(mc, 35, 0);
                    int from = slot(mc, target);
                    pickup(mc, from, 0);
                    pickup(mc, 45, 1);
                    if (!mc.player.containerMenu.getCarried().isEmpty()) pickup(mc, from, 0);
                });
        rod.top();
        rod.useBowl("start");
        run.step("three seconds", 65, mc -> {});
        run.verifyCue("ready");
        rod.useBowl("steam");
        run.step("stand after cooking", 5, mc -> mc.options.keyShift.setDown(false));
        run.inspect(
                "warm plate",
                4,
                p -> {
                    var status = SpringSupper.status(p);
                    check(
                            status != null
                                    && !status.drink()
                                    && status.near()
                                    && status.seconds() >= 297
                                    && status.cod() == (target == Items.COD)
                                    && SpringFishing.remaining(p, target) == 0
                                    && p.getOffhandItem()
                                            .is(
                                                    status.cod()
                                                            ? Items.COOKED_COD
                                                            : Items.COOKED_SALMON),
                            "Unserved plate " + status);
                    System.out.println(
                            "SUPPER_COOK item="
                                    + target
                                    + " seconds="
                                    + status.seconds()
                                    + " tag="
                                    + name
                                    + " stacked="
                                    + stacked);
                });
        run.step(
                "ready the plate",
                5,
                mc -> {
                    if (stacked) {
                        pickup(mc, 38, 0);
                        pickup(mc, 45, 0);
                        check(mc.player.getOffhandItem().getCount() == 2, "Need two cooked salmon");
                    } else {
                        pickup(mc, 45, 0);
                        pickup(mc, 44, 0);
                        pickup(mc, 35, 0);
                        pickup(mc, 45, 0);
                    }
                });
    }

    private void swapBowl() {
        run.step(
                "swap bowl and lantern",
                7,
                mc -> {
                    pickup(mc, 37, 0);
                    pickup(mc, 45, 0);
                    pickup(mc, 37, 0);
                    check(mc.player.containerMenu.getCarried().isEmpty(), "Carried bowl");
                });
    }

    private static void measure(Minecraft mc, Component value, int max) {
        int width = mc.font.width(value);
        String text = value.getString();
        check(
                !text.contains(".absmod.")
                        && !text.isBlank()
                        && !text.contains("%s")
                        && width > 0
                        && width <= max,
                "Supper text " + text + " actual=" + width + " max=" + max);
    }

    private void panel(int tab, String step) {
        run.until(
                "open " + step,
                80,
                mc -> {
                    if (!(mc.screen instanceof CatJournalScreen screen)
                            || screen.getMenu().containerId == oldWindow) return false;
                    var groups = screen.getTitle().getSiblings();
                    check(groups.size() == 4, "Wrong journal");
                    var rows = groups.get(2).getSiblings();
                    var tabs = groups.get(3).getSiblings();
                    check(rows.size() == 5 && tabs.size() == 6, "Invalid journal shape");
                    check(
                            groups.get(0)
                                    .getString()
                                    .endsWith(
                                            Component.translatable(
                                                            "supper.absmod.ui.tab." + TABS.get(tab))
                                                    .getString()),
                            "Wrong tab");
                    check(screen.width >= 320 && screen.height >= 240, "Too small");
                    for (int i = 0; i < 2; i++) measure(mc, groups.get(i), 274);
                    for (var row : rows)
                        for (int i = 1; i <= 2; i++) measure(mc, row.getSiblings().get(i), 258);
                    for (var button : tabs) measure(mc, button.getSiblings().get(1), 85);
                    measure(mc, Component.translatable("supper.absmod.ui.catch", 300, 300), 258);
                    measure(mc, Component.translatable("supper.absmod.ui.sips", 4, 120), 274);
                    measure(mc, Component.translatable("supper.absmod.ui.plate", 4, 300), 274);
                    for (String key :
                            List.of(
                                    "cat_left",
                                    "cat_no",
                                    "cat_yes",
                                    "away",
                                    "warm",
                                    "late",
                                    "lamp",
                                    "hunger",
                                    "bank"))
                        measure(mc, Component.translatable("supper.absmod.ui." + key), 258);
                    System.out.println(
                            "SUPPER_PANEL name="
                                    + step
                                    + " tab="
                                    + TABS.get(tab)
                                    + " window="
                                    + screen.getMenu().containerId
                                    + " size="
                                    + screen.width
                                    + "x"
                                    + screen.height
                                    + " rows=5 summary="
                                    + groups.get(1).getString());
                    oldWindow = screen.getMenu().containerId;
                    return true;
                });
        run.capture(step);
    }

    private void openBook(String step, boolean all) {
        run.select(7);
        swapBowl();
        run.step("look in air", 5, mc -> mc.player.setXRot(-25));
        run.step("use field guide", 5, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        panel(0, step + "-book");
        for (int i : all ? new int[] {5, 1, 2, 3, 4} : new int[] {1}) {
            run.step(
                    "click tab " + i,
                    4,
                    mc -> {
                        var buttons =
                                mc.screen.children().stream()
                                        .filter(Button.class::isInstance)
                                        .map(Button.class::cast)
                                        .toList();
                        check(buttons.size() == 6 && buttons.get(i).active, "Unavailable tab " + i);
                        buttons.get(i).onPress();
                    });
            panel(i == 5 ? 0 : i, step + "-" + (i == 5 ? "refresh" : TABS.get(i)));
        }
        run.step("close", 4, mc -> mc.screen.onClose());
        run.until(
                "exit guide",
                50,
                mc -> mc.screen == null && server(mc, p -> p.containerMenu == p.inventoryMenu));
        swapBowl();
    }

    private void first() {
        rod.dinnerTrip();
        run.inspect(
                "drinks and cat",
                3,
                p -> {
                    var inv = p.getInventory();
                    inv.setItem(2, new ItemStack(Items.COOKED_SALMON, 2));
                    inv.setItem(5, new ItemStack(tea, 3));
                    inv.setItem(6, new ItemStack(cordial, 2));
                    inv.setItem(7, item("field_guide").getDefaultInstance());
                    guest = seat(p, 10.4, 6.0).getUUID();
                    p.inventoryMenu.broadcastChanges();
                    progress(p, 0, 0, "start");
                });
        openBook("01-welcome", true);
        cook(Items.COD, "cod-tea", false);
        openBook("02-plate", false);
        eat(5, tea, false, "early-tea");
        eat(2, Items.COOKED_SALMON, false, "wrong-kind");
        eat(8, Items.COOKED_COD, true, "stop-fish");
        run.inspect(
                "daytime meal",
                4,
                p -> {
                    progress(p, 0, 0, "not-yet");
                    check(
                            SpringSupper.status(p) != null
                                    && !SpringSupper.status(p).drink()
                                    && !p.hasEffect(MobEffects.FIRE_RESISTANCE),
                            "Incorrect first course");
                    p.serverLevel().setDayTime(6000L);
                });
        eat(8, Items.COOKED_COD, false, "cod-1");
        run.inspect(
                "switch to a second cat",
                8,
                p -> {
                    progress(p, 1, 0, "fish");
                    var first = SpringSupper.status(p);
                    check(
                            first != null
                                    && first.drink()
                                    && first.cat()
                                    && first.seated()
                                    && first.light()
                                    && !first.sameNight()
                                    && first.seconds() >= 118,
                            "Day meal " + first);
                    p.serverLevel().setDayTime(14000L);
                    var cat = (Cat) p.serverLevel().getEntity(guest);
                    cat.teleportTo(13.5, 100, 4.5);
                    seat(p, 6.7, 6.0);
                    var after = SpringSupper.status(p);
                    check(
                            !after.seated() && !after.sameNight(),
                            "Changed cat or night was accepted");
                });
        run.capture("03-bite");
        openBook("04-missing", false);
        eat(5, tea, true, "stop-tea");
        run.inspect(
                "still serving",
                5,
                p -> {
                    progress(p, 1, 0, "not-drunk");
                    check(
                            SpringSupper.status(p).drink()
                                    && !p.hasEffect(MobEffects.FIRE_RESISTANCE),
                            "Interrupted tea finished");
                });
        eat(5, tea, false, "tea-1");
        run.inspect(
                "honey tea",
                5,
                p -> {
                    progress(p, 3, 1, "cod-tea");
                    var effect = p.getEffect(MobEffects.FIRE_RESISTANCE);
                    check(
                            effect != null
                                    && effect.getDuration() >= 1160
                                    && effect.getDuration() <= 1200
                                    && effect.getAmplifier() == 0
                                    && SpringSupper.status(p) == null,
                            "Missing fire resistance");
                    System.out.println(
                            "SUPPER_BUFF id=fire duration=" + effect.getDuration() + " level=0");
                });
        run.capture("05-tea");
        openBook("06-quarter", false);
        run.select(0);
    }

    private void finish() {
        run.inspect(
                "load quarter",
                5,
                p -> {
                    check(SpringSupper.status(p) == null, "Supper leaked across launch");
                    progress(p, 3, 1, "reload");
                });
        openBook("07-reload", false);
        cook(Items.COD, "cod-cordial", false);
        eat(8, Items.COOKED_COD, false, "cod-2");
        run.inspect(
                "lamp and cat",
                6,
                p -> {
                    var status = SpringSupper.status(p);
                    check(
                            status != null
                                    && status.cat()
                                    && status.seated()
                                    && status.light()
                                    && status.sameNight()
                                    && status.near(),
                            "Expected cat and lamp " + status);
                });
        run.step(
                "view dinner guest",
                4,
                mc -> {
                    mc.player.setYRot(108);
                    mc.player.setXRot(34);
                });
        run.capture("08-guest");
        openBook("09-night", false);
        eat(6, cordial, false, "cordial-1");
        run.inspect(
                "fresh cordial",
                5,
                p -> {
                    progress(p, 31, 3, "cod-cordial");
                    var effect = p.getEffect(MobEffects.DOLPHINS_GRACE);
                    check(
                            effect != null
                                    && effect.getDuration() >= 1160
                                    && effect.getDuration() <= 1200
                                    && effect.getAmplifier() == 0
                                    && SpringSupper.status(p) == null,
                            "Wrong dolphin effect");
                    System.out.println(
                            "SUPPER_BUFF id=swim duration=" + effect.getDuration() + " level=0");
                });
        run.capture("10-cordial");
        openBook("11-half", true);
        cook(Items.SALMON, "salmon-tea", true);
        eat(-1, Items.COOKED_SALMON, false, "salmon-1");
        run.step(
                "retrieve lamp",
                5,
                mc -> {
                    check(
                            mc.player.getOffhandItem().is(Items.COOKED_SALMON)
                                    && mc.player.getOffhandItem().getCount() == 1,
                            "Stacked meal consumed twice");
                    pickup(mc, 45, 0);
                    pickup(mc, 38, 0);
                    pickup(mc, 35, 0);
                    pickup(mc, 45, 0);
                });
        run.inspect(
                "stronger previous effect",
                5,
                p -> p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 850, 1)));
        eat(5, tea, false, "tea-2");
        run.inspect(
                "no downgrade",
                6,
                p -> {
                    progress(p, 31, 7, "salmon-tea");
                    var effect = p.getEffect(MobEffects.FIRE_RESISTANCE);
                    check(
                            effect != null
                                    && effect.getAmplifier() == 1
                                    && effect.getDuration() > 730
                                    && effect.getDuration() < 850,
                            "Damaged stronger effect");
                    System.out.println(
                            "SUPPER_BUFF id=strong duration=" + effect.getDuration() + " level=1");
                });
        run.capture("12-strong");
        cook(Items.SALMON, "salmon-cordial", false);
        eat(8, Items.COOKED_SALMON, false, "salmon-2");
        run.inspect(
                "infinite previous effect",
                5,
                p -> p.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, -1, 0)));
        eat(6, cordial, false, "cordial-2");
        run.inspect(
                "infinite preserved",
                6,
                p -> {
                    progress(p, 63, 15, "salmon-cordial");
                    check(
                            p.getEffect(MobEffects.DOLPHINS_GRACE).isInfiniteDuration(),
                            "Lost infinite effect");
                    System.out.println("SUPPER_BUFF id=infinite duration=-1 level=0");
                });
        run.capture("13-complete");
        openBook("14-full", true);
        run.select(0);
    }

    private void recheck() {
        run.inspect(
                "load finished menu",
                5,
                p -> {
                    progress(p, 63, 15, "reload-all");
                    check(
                            SpringSupper.status(p) == null
                                    && p.getInventory().countItem(Items.GLASS_BOTTLE) == 5,
                            "Unexpected reentry");
                });
        openBook("15-return", true);
        run.select(0);
    }
}
