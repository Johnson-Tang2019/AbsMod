"""Compare all 17 unenchanted 1.21.1 boss profiles using live Java and TaCZ data, without launching a world."""

from argparse import ArgumentParser
import json
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "common/src/minecraft1211/java/com/abyssredemption/absmod"
GUNS = ROOT / "1.21.1NeoForge/src/main/resources/data/absmod/data/guns"


def table(text, field):
    group = re.search(r"\b" + field + r"\s*=\s*\{([^}]*)}", text)
    if not group:
        raise ValueError(field)
    return [float(x.rstrip("Ff")) for x in group[1].split(",")]


def rows(dark):
    weapons = (JAVA / "item/BlossomWeaponStage.java").read_text("utf-8")
    pressure = (JAVA / "combat/BossPressure.java").read_text("utf-8")
    blades = (JAVA / ("item/DarkBladeStage.java" if dark else "item/MeowBladeStage.java")).read_text("utf-8")
    tiers = [(int(i), float(d), float(s)) for i, d, s in re.findall(
        r'STAGE_\d+\(\s*(\d+),\s*(?:"[^"]+",\s*)?([\d.]+)F?,\s*([\d.]+)F\)', blades)]
    stacks = {int(i): int(n) for i, n in re.findall(r"case STAGE_(\d+) -> (\d+);", blades)}
    scales = table(pressure, "DARK_BLADE" if dark else "BLADE")
    bonus = table(weapons, "DUSK_DRAW" if dark else "DRAW")
    magic = table(weapons, "DUSK_SPELL" if dark else "SPELL")
    recovery = table(pressure, "FOCUSED")
    if not len(scales) == len(tiers) == len(bonus) == len(magic) == (8 if dark else 9):
        raise ValueError("Tier count")
    if "stage.dark() ? 22 :" not in pressure or "damage * 1.12F" not in pressure:
        raise ValueError("Review new clock or bow coefficients")
    for i, d, s in tiers:
        gun_id = ("dark_" if dark else "") + "blossom_gun" + (f"_stage_{i}" if i > 1 else "")
        gun = json.loads((GUNS / (gun_id + ".json")).read_bytes())
        rounds = gun["ammo_amount"]
        cycle = rounds * 60 / gun["rpm"] + gun["reload"]["cooldown"]["empty"]
        gun_dps = gun["bullet"]["damage"] * rounds / cycle
        initial = d * s * scales[i - 1]
        max_blade = initial * (1 + .01 * stacks.get(i, 0)) ** 2
        # Model the mean of the full-draw critical roll at speed 3 before flight or rounding.
        arrow = (2 + bonus[i - 1]) * 3 * 1.25 * (1.12 if dark else 1)
        bow_dps = arrow / (1.5 if dark else 1)
        staff_dps = magic[i - 1] * 20 / (22 if dark else recovery[i - 1])
        if not (.77 <= staff_dps / gun_dps <= 1.10 and .85 <= bow_dps / gun_dps <= 1.30
                and 1.10 <= initial / gun_dps <= 1.45 and max_blade / gun_dps <= 1.98):
            raise ValueError((gun_id, initial, max_blade, bow_dps, staff_dps, gun_dps))
        if arrow <= max(magic[i - 1], d * scales[i - 1], gun["bullet"]["damage"]):
            raise ValueError("Draw identity " + gun_id)
        yield i, initial, max_blade, arrow, bow_dps, staff_dps, gun_dps


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--table", action="store_true")
    args = parser.parse_args()
    for dark in (False, True):
        previous = None
        for values in rows(dark):
            if previous and any(old >= new for old, new in zip(previous[1:], values[1:])):
                raise ValueError(("Non-increasing tier", previous, values))
            previous = values
            if args.table:
                print("| " + ("暗樱" if dark else "普通") + str(values[0]) + " | "
                      + " | ".join(f"{v:.1f}" for v in values[1:]) + " |")
    print("PRESSURE_PROJECTION_PASS profiles=17 roles=4 no_armor no_latency")


if __name__ == "__main__":
    main()
