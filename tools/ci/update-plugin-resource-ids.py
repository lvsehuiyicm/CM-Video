"""Retain allocated Android resource IDs for independently distributed UI plugins."""
from pathlib import Path
import argparse


def update(root, variant="universalRelease"):
    generated = root / "app-mobile/build/intermediates/stable_resource_ids_file" / variant / f"process{variant[0].upper() + variant[1:]}Resources/stableIds.txt"
    reserved = root / "tools/plugin-api/resource-ids.txt"
    values = {}
    for path in (reserved, generated):
        for line in path.read_text(encoding="utf-8").splitlines():
            name, identity = line.rsplit(" = ", 1)
            if name in values and values[name] != identity:
                raise ValueError(f"Published resource ID changed: {name}")
            values[name] = identity
    reserved.write_text("".join(f"{name} = {identity}\n" for name, identity in sorted(values.items())), encoding="utf-8")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    args = parser.parse_args()
    update(args.root)
