"""Print the build-batch watermark carried by a host APK or plugin packages.

Usage: python tools/ci/report-batch.py <host.apk> [plugin.koreplugin ...]

Every release stamps one batch id into the signed manifests. A leaked artifact can be traced to the
release it came from, and removing the stamp requires re-signing, which the host certificate gate
already rejects.
"""

import argparse
import json
import re
import sys
import zipfile


def read_batch(path):
    try:
        with zipfile.ZipFile(path) as archive:
            if "assets/koreplay/protection.json" in archive.namelist():
                manifest = json.loads(archive.read("assets/koreplay/protection.json"))
                return manifest.get("batchId"), "host"
            manifest = json.loads(archive.read("plugin.json"))
            return manifest.get("batchId"), manifest.get("pluginId", "?")
    except (KeyError, zipfile.BadZipFile) as error:
        return None, "error: %s" % error


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("artifacts", nargs="+")
    arguments = parser.parse_args()
    batches = {}
    for path in arguments.artifacts:
        batch, kind = read_batch(path)
        if batch is None:
            print("%s: no batch id (%s)" % (path, kind))
            continue
        if not re.fullmatch(r"[0-9a-f]{16}", batch):
            print("%s: malformed batch id %r" % (path, batch))
            return 1
        batches.setdefault(batch, []).append(path)
        print("%s: %s (%s)" % (path, batch, kind))
    if len(batches) > 1:
        print("mixed batch ids: %s" % ", ".join(sorted(batches)))
        return 1
    if not batches:
        return 1
    print("batch %s across %d artifact(s)" % (next(iter(batches)), len(arguments.artifacts)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
