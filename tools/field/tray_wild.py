"""Gather natural amethyst, craft a spring and tray, plant and harvest in one normal overworld."""

import run
from tray_session import BASE, field_main
from tray_wild_check import verify


RECORDS = BASE / "natural/records"


def launch(home, world, client, props):
    return run.launch_client(home, *client, [*props, "-Dabsmod.testLocale=zh_cn"], 510)


def main():
    field_main(__doc__, "wild", RECORDS, launch, verify)


if __name__ == "__main__":
    main()
