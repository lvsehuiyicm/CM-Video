"""Import the pinned FongMi changes onto official Media3 1.11.1 sources.

This maintenance tool is not invoked by Gradle. Imported sources and native
dependencies are committed so normal Android builds do not contact GitHub.
"""
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
import argparse
import hashlib
import gzip
import json
import os
import re
import subprocess
import shutil
import tempfile
import time
import urllib.request
import zipfile

FONGMI_COMMIT = "3c2cbe8ac742c2fe15eff52f03eeb3b1b648848d"
VERSION = "1.11.1"
MODULES = ("common", "container", "datasource", "database", "decoder",
           "extractor", "exoplayer", "ui", "datasource_rtmp",
           "exoplayer_dash", "exoplayer_hls", "exoplayer_rtsp", "decoder_ffmpeg")


def fetch(url, destination):
    if destination.exists():
        return destination.read_bytes()
    for attempt in range(4):
        try:
            with urllib.request.urlopen(url, timeout=120) as response:
                content = response.read()
            destination.parent.mkdir(parents=True, exist_ok=True)
            destination.write_bytes(content)
            return content
        except Exception:
            if attempt == 3:
                raise
            time.sleep(attempt + 1)


def main():
    parser = argparse.ArgumentParser()
    inputs = Path(__file__).resolve().parent / "media3-import"
    parser.add_argument("--fork-diff", type=Path, default=inputs / "fork.patch.gz")
    parser.add_argument("--upstream-diff", type=Path, default=inputs / "official.patch.gz")
    parser.add_argument("--file-list", type=Path, default=inputs / "files.json")
    parser.add_argument("--output", type=Path, required=True,
                        help="New empty staging directory; review before replacing vendored sources")
    parser.add_argument("--skip-local-patch", action="store_true")
    args = parser.parse_args()
    root = args.output.resolve()
    if root.exists() and any(root.iterdir()):
        raise SystemExit("Output must be empty: refusing to overwrite local work")
    def read_diff(path):
        return (gzip.decompress(path.read_bytes()) if path.suffix == '.gz' else path.read_bytes()).decode('utf-8')
    cache = Path.home() / ".gradle/caches/modules-2/files-2.1/androidx.media3"
    download_cache = Path(tempfile.gettempdir()) / "koreplay-media3-import"
    fork_diff = read_diff(args.fork_diff)
    upstream_changed = set(re.findall(r"^diff --git a/(\S+) b/", read_diff(args.upstream_diff), re.M))
    blocks = re.split(r"(?=^diff --git )", fork_diff, flags=re.M)
    changed = {}
    for block in blocks:
        match = re.match(r"diff --git a/(\S+) b/(\S+)", block)
        if not match:
            continue
        path = match.group(2)
        if any(path.startswith(f"libraries/{module}/src/main/") for module in MODULES):
            changed[path] = block

    # Maven source JARs plus AAR resources provide the complete official base.
    for module in MODULES:
        if module == "decoder_ffmpeg":
            continue
        artifact = "media3-" + module.replace("_", "-")
        artifact_cache = cache / artifact / VERSION
        for extension in ("sources.jar", "aar"):
            files = list(artifact_cache.rglob(f"*-{extension}" if extension == "sources.jar" else "*.aar"))
            source = files[0] if files else download_cache / "maven" / f"{artifact}-{VERSION}.{extension}"
            if not source.exists():
                suffix = "-sources.jar" if extension == "sources.jar" else ".aar"
                fetch(f"https://dl.google.com/dl/android/maven2/androidx/media3/{artifact}/{VERSION}/{artifact}-{VERSION}{suffix}", source)
            with zipfile.ZipFile(source) as archive:
                for name in archive.namelist():
                    if extension == "sources.jar" and name.endswith((".java", ".kt")):
                        target = root / "libraries" / module / "src/main/java" / name
                    elif extension == "aar" and name.startswith("assets/") and not name.endswith("/"):
                        target = root / "libraries" / module / "src/main" / name
                    elif extension == "aar" and name == "proguard.txt":
                        target = root / "libraries" / module / "consumer-rules.pro"
                    else:
                        continue
                    target.parent.mkdir(parents=True, exist_ok=True)
                    target.write_bytes(archive.read(name))

    paths = json.loads(args.file_list.read_text(encoding="utf-8-sig"))["paths"]
    # Native headers, ABI binaries and renderer SDK must come from the same commit.
    downloads = set(changed)
    downloads.update(path for path in paths if path.startswith("libraries/decoder_ffmpeg/src/main/"))
    downloads.update(path for path in paths if any(
        path.startswith(f"libraries/{module}/src/main/res/") or
        path == f"libraries/{module}/proguard-rules.txt" for module in MODULES))
    downloads.update(f"libraries/{module}/build.gradle.kts" for module in MODULES)
    downloads.update(("LICENSE", "gradle/libs.versions.toml"))
    deleted = {path for path, block in changed.items() if "deleted file mode" in block}
    downloads -= deleted
    results = {}
    with ThreadPoolExecutor(max_workers=20) as executor:
        pending = {executor.submit(fetch,
            f"https://raw.githubusercontent.com/FongMi/media/{FONGMI_COMMIT}/{path}",
            download_cache / FONGMI_COMMIT / path): path for path in downloads}
        for index, future in enumerate(as_completed(pending), 1):
            path = pending[future]
            results[path] = future.result()
            if index % 40 == 0 or index == len(pending):
                print(f"Downloaded {index}/{len(pending)}", flush=True)

    conflicts = []
    manifest = {}
    for path, content in results.items():
        manifest[path] = hashlib.sha256(content).hexdigest()
        if path.endswith('/proguard-rules.txt'):
            target = root / path.replace('/proguard-rules.txt', '/consumer-rules.pro')
        elif not "/src/main/" in path:
            target = root / "upstream" / path
        else:
            target = root / path
            if target.exists() and path in upstream_changed and path in changed:
                official = target.read_bytes()
                base = fetch(f"https://raw.githubusercontent.com/androidx/media/1.11.0/{path}", download_cache / "1.11.0" / path)
                if official != base and content != base and official != content:
                    ours = download_cache / "merge" / path
                    theirs = download_cache / FONGMI_COMMIT / path
                    ancestor = download_cache / "1.11.0" / path
                    ours.parent.mkdir(parents=True, exist_ok=True)
                    ours.write_bytes(official)
                    merge = subprocess.run(["git", "merge-file", "-p", "-L", "Media3-1.11.1", "-L", "Media3-1.11.0", "-L", "FongMi", str(ours), str(ancestor), str(theirs)], capture_output=True)
                    if merge.returncode > 0:
                        conflicts.append(path)
                    elif merge.returncode < 0:
                        raise RuntimeError(merge.stderr.decode())
                    content = merge.stdout
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(content)
    for path in deleted:
        (root / path).unlink(missing_ok=True)
    (root / "upstream-manifest.json").write_text(json.dumps({"repository": "FongMi/media", "commit": FONGMI_COMMIT, "officialBase": VERSION, "sha256": manifest}, indent=2) + "\n", encoding="utf-8")
    if not args.skip_local_patch:
        # A neutral directory prefix makes git apply independent of the enclosing checkout.
        subprocess.run(['git', '-c', 'core.autocrlf=false', 'apply', '--no-index', '--whitespace=nowarn', str(inputs / 'local-adaptations.patch')],
                       cwd=root, env={**os.environ, 'GIT_CEILING_DIRECTORIES': str(root.parent)}, check=True)
        conflicts = [path for path in conflicts if b'<<<<<<< Media3-1.11.1' in (root / path).read_bytes()]
        expected = json.loads((inputs / 'adapted-sources.sha256.json').read_text(encoding='utf-8'))
        for path, digest in expected.items():
            target = root / path
            if not target.exists():
                # Gradle modules with no additional shrinker rules keep an empty file.
                if path.endswith('/consumer-rules.pro') and digest == hashlib.sha256(b'').hexdigest():
                    target.touch()
            if hashlib.sha256(target.read_bytes()).hexdigest() != digest:
                raise RuntimeError(f'Imported source differs from reviewed snapshot: {path}')
        scaffold = Path(__file__).resolve().parents[1] / 'third_party/media3'
        shutil.copyfile(scaffold / 'module.gradle', root / 'module.gradle')
        for module in MODULES:
            shutil.copyfile(scaffold / 'libraries' / module / 'build.gradle', root / 'libraries' / module / 'build.gradle')
    if conflicts:
        (root / "merge-conflicts.txt").write_text("\n".join(conflicts), encoding="utf-8")
    print(f"Imported to {root}. Merge conflicts: {len(conflicts)}", flush=True)
    for path in conflicts:
        print(path, flush=True)


if __name__ == "__main__":
    main()
