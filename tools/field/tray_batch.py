"""Exercise 48 survival trays and an unrelated vanilla button across an actual chunk unload."""

from concurrent.futures import ThreadPoolExecutor, wait
import shutil

import run
from tray_batch_check import verify
from tray_session import BASE, field_main


RECORDS = BASE / "batch/records"


def launch(home, world, client, props):
    """Freeze the absent chunk before the server reloads it and rewrites its timer delays."""
    qa, frozen = home / "qa.log", home / "unloaded.mca"
    with ThreadPoolExecutor(max_workers=1) as pool:
        child = pool.submit(run.launch_client, home, *client, props, 450)
        while not wait([child], timeout=1).done:
            if qa.is_file() and not frozen.exists():
                data = qa.read_bytes()
                if b"BATCH_ABSENT " in data and b"BATCH_RETURN " not in data:
                    shutil.copyfile(home / "saves" / world / "region/r.0.0.mca", frozen)
        return child.result()


def main():
    field_main(__doc__, "batch", RECORDS, launch, verify)


if __name__ == "__main__":
    main()
