package test.local.absfield;

import static test.local.absfield.OrchardSite.*;

import java.util.ArrayDeque;
import java.util.Queue;

/** The expected stage uses the low two bits. Bit 2 is the persisted pollination flag. */
final class OrchardPlan {
    enum Action {
        PLANT(FLOWER), GROW(MEAL), SWEEP(BRUSH), PICK(EMPTY), TAP(STICK),
        REMOVE(EMPTY), CHANGE(SPARE), RETURN(BRUSH), REPLACE(BRUSH), SUN(EMPTY);

        final int hand;
        Action(int slot) { hand = slot; }

        boolean use() {
            return this == PLANT || this == GROW || this == SWEEP || this == PICK || this == TAP;
        }
    }

    record Step(String name, Action action, int branch, int before, int after, int least, int most, String cue) {
        int gain() {
            return switch (cue) {
                case "collect" -> 1;
                case "pollinate" -> 2;
                case "harvest" -> 4;
                default -> 0;
            };
        }
    }

    final Queue<Step> sequence = new ArrayDeque<>();

    OrchardPlan() {
        if (!MODE.copy()) {
            for (int i = 0; i < 4; ++i) add("plant" + i, Action.PLANT, i, -1, 0);
        }
        switch (MODE) {
            case LEGACY -> {
                for (int i = 1; i < 4; ++i)
                    for (int age = 0; age < i; ++age) meal(i, age);
            }
            case UPGRADE -> {
                brush("oldGreen", 2, 2, "need_bud");
                brush("firstLoad", 0, 0, "collect");
                pair("oldPair", 1, 1);
                brush("markedAgain", 1, 6, "already");
                meal(1, 6);
                brush("noBrushPick", 1, 7, "ripe");
                pick("oldFruit", 3, false);
                add("emptyAgain", Action.PICK, 3, 0, 0);
                brush("loadBeforeQuit", 0, 0, "collect");
            }
            case REOPEN -> {
                brush("afterReconnect", 2, 2, "need_bud");
                pick("savedPick", 1, true);
                add("savedRepeat", Action.PICK, 1, 0, 0);
                for (int age = 0; age < 3; ++age) meal(1, age);
                pick("nextOrdinary", 1, false);
            }
            case FRESH -> {
                meal(3, 0);
                meal(3, 1);
                brush("breakLoad", 0, 0, "collect");
                pair("breakPair", 3, 2);
                sequence.add(new Step("breakRipe", Action.REMOVE, 3, 7, -1, 1, 1, "-"));
                brush("feedLoad", 0, 0, "collect");
                pair("feedPair", 1, 0);
                meal(1, 5);
                meal(1, 6);
                brush("guardRipe", 1, 7, "ripe");
                pick("fedPick", 1, true);
                add("fedRepeat", Action.PICK, 1, 0, 0);
                brush("sunLoad", 0, 0, "collect");
                pair("sunPair", 2, 0);
                add("waitForSun", Action.SUN, 2, 5, 7);
                pick("sunPick", 2, true);
                add("sunRepeat", Action.PICK, 2, 0, 0);
            }
            case CONTROLS -> {
                meal(2, 0);
                meal(3, 0);
                meal(3, 1);
                brush("cancelLoad", 0, 0, "collect");
                brush("sameBud", 0, 0, "cancel");
                brush("afterCancel", 2, 1, "need_bud");
                brush("changeLoad", 0, 0, "collect");
                add("toTwin", Action.CHANGE, 0, 0, 0);
                add("backToOriginal", Action.RETURN, 0, 0, 0);
                brush("afterChange", 2, 1, "need_bud");
                brush("replaceLoad", 0, 0, "collect");
                add("swapInPlace", Action.REPLACE, 0, 0, 0);
                brush("afterReplace", 2, 1, "need_bud");
                brush("stickLoad", 0, 0, "collect");
                pair("stickPair", 3, 2);
                brush("stickRipe", 3, 7, "ripe");
                sequence.add(new Step("stickPick", Action.TAP, 3, 7, 0, 2, 3, "-"));
                brush("priorLoad", 0, 0, "collect");
                pair("firstMark", 1, 0);
                brush("nextLoad", 0, 0, "collect");
                brush("noDuplicate", 1, 5, "already");
                pair("otherMark", 2, 1);
            }
        }
    }

    private void add(String name, Action action, int branch, int before, int after) {
        sequence.add(new Step(name, action, branch, before, after, 0, 0, "-"));
    }

    private void meal(int branch, int before) {
        add("feed" + branch + "_" + before, Action.GROW, branch, before, before + 1);
    }

    private void brush(String name, int branch, int age, String cue) {
        sequence.add(new Step(name, Action.SWEEP, branch, age, age, 0, 0, cue));
    }

    private void pair(String name, int branch, int age) {
        sequence.add(new Step(name, Action.SWEEP, branch, age, age + 5, 0, 0, "pollinate"));
    }

    private void pick(String name, int branch, boolean bonus) {
        sequence.add(new Step(name, Action.PICK, branch, bonus ? 7 : 3, 0,
                bonus ? 3 : 2, bonus ? 4 : 3, bonus ? "harvest" : "-"));
    }
}
