"""Fetch the CI-built obfuscating toolchain and rebuild the guard with it, then compare.

Usage: python tools/ci/fetch-ollvm.py [--extract-to <dir>]

Requires an authenticated gh CLI. Downloads the newest koreplay-ollvm-* release asset.
"""
import argparse
import pathlib
import subprocess
import sys
import tarfile

REPO = "ingriddaleusag-dotcom/Koreplay"


def run(*args, **kwargs):
    return subprocess.run(args, check=True, capture_output=True, text=True, **kwargs).stdout


TOOLCHAIN_TAG = "toolchain-llvm14-pluto"


def newest_asset():
    assets = run("gh", "release", "view", TOOLCHAIN_TAG, "--repo", REPO, "--json", "assets",
                 "--jq", '.assets[] | select(.name | startswith("koreplay-ollvm-")) | .name').split()
    if assets:
        return TOOLCHAIN_TAG, assets[0]
    # 兼容早期把工具链挂在产品 release 上的仓库
    tags = run("gh", "release", "list", "--repo", REPO, "--limit", "30", "--json", "tagName",
               "--jq", ".[].tagName").split()
    for tag in tags:
        assets = run("gh", "release", "view", tag, "--repo", REPO, "--json", "assets",
                     "--jq", '.assets[] | select(.name | startswith("koreplay-ollvm-")) | .name').split()
        if assets:
            return tag, assets[0]
    return None, None


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--extract-to", default=str(pathlib.Path("build") / "ollvm"))
    arguments = parser.parse_args()

    tag, asset = newest_asset()
    if asset is None:
        print("no koreplay-ollvm asset on any recent release; run the toolchain workflow first")
        return 1
    target = pathlib.Path(arguments.extract_to)
    target.mkdir(parents=True, exist_ok=True)
    run("gh", "release", "download", tag, "--repo", REPO, "--pattern", asset, "--dir", str(target.parent),
        "--clobber")
    archive = target.parent / asset
    with tarfile.open(archive) as bundle:
        bundle.extractall(target)
    print("toolchain:", archive)
    print("extracted to:", target)
    print("use -PmobileOllvmDir=%s" % target)
    return 0


if __name__ == "__main__":
    sys.exit(main())
