#!/usr/bin/env python3
"""Source/dependency identities for independently released playback plugins.

These identities decide whether an already released, compatible player can be
reused. They are deliberately independent of whole-application R8 output,
version numbers, changelogs, release scripts and UI/extension implementation.
They do not replace signature, runtime compatibility or native-content checks.

Repository source dependencies are followed conservatively by imports, qualified
type references and same-package types. A referenced source file is included in
full (including constants and inherited implementation), not just its API.
External dependency declarations and checked-in libraries are included. Mutable
Maven artifacts under an unchanged coordinate cannot be identified by Git; the
publisher must also compare packaged non-DEX files before reusing an old plugin.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess


INPUT_SCHEME = "player-inputs-v1"
ABIS = ("arm64-v8a", "armeabi-v7a")
PLAYERS = ("media3", "ijk")
SOURCE = re.compile(r"(?:^|/)src/(?:main|media3|universal|release)/(?:java|kotlin)/.*\.(?:java|kt)$")
PACKAGE = re.compile(r"\bpackage\s+([\w.]+)")
IMPORT = re.compile(r"\bimport\s+(?:static\s+)?([\w$]+(?:\.[\w$]+)*(?:\.\*)?)")
QUALIFIED = re.compile(r"\b(?:[a-z_$][\w$]*\.)+[A-Z_$][\w$]*(?:\.[\w$]+)*")
COMMENTS = re.compile(r'//[^\n]*|/\*.*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', re.S)
ARCHITECTURE = re.compile(r"(?:^|[/.-])(arm64-v8a|armeabi-v7a)(?=[/.-]|$)")
TEXT_SUFFIXES = {".java", ".kt", ".gradle", ".kts", ".properties", ".xml", ".pro", ".txt", ".h", ".hpp", ".c", ".cc", ".cpp", ".mk", ".cmake", ".sha256"}


def git(root, *arguments, input=None):
    result = subprocess.run(["git", "-C", str(root), *arguments], input=input,
                            stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False)
    if result.returncode:
        raise ValueError(f"git {arguments[0]} failed: {result.stderr.decode('utf-8', 'replace').strip()}")
    return result.stdout


class Snapshot:
    """Read a Git tree or the working tree without changing the index/checkout."""
    def __init__(self, root, ref=None):
        self.root = Path(root).resolve()
        self.ref = ref
        self.blobs = {}
        self.cache = {}
        if ref is not None:
            tree = git(self.root, "rev-parse", "--verify", "--end-of-options", f"{ref}^{{tree}}").decode().strip()
            for entry in git(self.root, "ls-tree", "-r", "-z", tree).split(b"\0"):
                if not entry:
                    continue
                header, path = entry.split(b"\t", 1)
                mode, kind, oid = header.split()
                if kind == b"blob":
                    self.blobs[path.decode("utf-8")] = oid.decode()
            self.paths = set(self.blobs)
        else:
            self.paths = {path.decode("utf-8") for path in git(self.root, "ls-files", "-z", "--cached", "--others", "--exclude-standard").split(b"\0") if path}
            self.paths = {path for path in self.paths if (self.root / path).is_file()}

    def preload(self, paths):
        paths = sorted(set(paths) - self.cache.keys())
        if not paths:
            return
        if self.ref is None:
            self.cache.update((path, (self.root / path).read_bytes()) for path in paths)
            return
        output = git(self.root, "cat-file", "--batch", input="".join(self.blobs[path] + "\n" for path in paths).encode())
        offset = 0
        for path in paths:
            end = output.index(b"\n", offset)
            header = output[offset:end].split()
            if len(header) != 3 or header[1] != b"blob":
                raise ValueError(f"Cannot read Git blob for {path}")
            size = int(header[2])
            self.cache[path] = output[end + 1:end + 1 + size]
            offset = end + size + 2

    def text(self, path):
        self.preload([path])
        return self.cache[path].decode("utf-8-sig").replace("\r\n", "\n")

    def digest(self, path, abi):
        if Path(path).suffix.lower() in TEXT_SUFFIXES or Path(path).name == "CMakeLists.txt":
            content = self.text(path)
            # One ABI's native provenance must not invalidate the other ABI.
            if path.endswith("native-dependencies.properties"):
                content = "\n".join(line for line in content.splitlines()
                                    if not (set(ARCHITECTURE.findall(line)) - {abi}))
            return "sha256:" + hashlib.sha256(content.encode()).hexdigest()
        # Git's object ID permits historical binary comparison without fetching
        # every large FFmpeg archive in a partial clone.
        if self.ref is not None:
            return "git-blob:" + self.blobs[path]
        file = self.root / path
        digest = hashlib.sha1(f"blob {file.stat().st_size}\0".encode())
        with file.open("rb") as stream:
            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                digest.update(chunk)
        return "git-blob:" + digest.hexdigest()


def source_owner(package, name):
    """Mirror only the playback cases of SealMobileApk.classCapability."""
    qualified = package + "." + name
    if ((qualified.startswith("androidx.media3.") and not qualified.startswith(("androidx.media3.common.", "androidx.media3.ui.")))
            or qualified.startswith(("xyz.doikki.videoplayer.exo.", "com.github.tvbox.osc.player.Exo"))):
        return "media3"
    if qualified.startswith(("tv.danmaku.ijk.", "xyz.doikki.videoplayer.ijk.", "com.github.tvbox.osc.player.Ijk")):
        return "ijk"
    return None


def source_closures(snapshot):
    paths = sorted(path for path in snapshot.paths if SOURCE.search(path))
    snapshot.preload(paths)
    sources, type_paths, packages = {}, {}, {}
    for path in paths:
        code = COMMENTS.sub(" ", snapshot.text(path))
        match = PACKAGE.search(code)
        if not match:
            continue
        package = match[1]
        name = Path(path).stem
        # Include top-level Kotlin declarations as well as ordinary Java files.
        names = {name} | set(re.findall(r"\b(?:class|interface|object|enum)\s+(\w+)", code))
        sources[path] = (package, names, code)
        for declared in names:
            type_paths.setdefault(package + "." + declared, set()).add(path)
        packages.setdefault(package, set()).add(path)

    def resolve(name):
        while "." in name:
            if name in type_paths:
                return type_paths[name]
            name = name.rsplit(".", 1)[0]
        return set()

    graph = {}
    for path, (package, names, code) in sources.items():
        dependencies = set()
        for imported in IMPORT.findall(code):
            dependencies.update(packages.get(imported[:-2], ()) if imported.endswith(".*") else resolve(imported))
        for qualified in QUALIFIED.findall(code):
            dependencies.update(resolve(qualified))
        for token in set(re.findall(r"\b[A-Z_$][\w$]*\b", code)):
            dependencies.update(type_paths.get(package + "." + token, ()))
        graph[path] = dependencies
    closures = {}
    for player in PLAYERS:
        selected = {path for path, (package, names, _) in sources.items()
                    if any(source_owner(package, name) == player for name in names)}
        pending = list(selected)
        while pending:
            for dependency in graph[pending.pop()] - selected:
                selected.add(dependency)
                pending.append(dependency)
        closures[player] = selected
    return closures


def module_root(path):
    return path.split("/src/", 1)[0]


def same_abi(path, abi):
    return not (set(ARCHITECTURE.findall(path)) - {abi})


def collect_inputs(root, ref=None):
    """Return {plugin/abi: {repository-relative input: stable digest}}.

    A source closure contains complete referenced files, intentionally preferring
    an extra rebuild on a relevant shared-file edit to missing an inlined constant.
    Whole UI modules, whole application resources and application build/version
    declarations are never added merely because they share the APK.
    """
    snapshot = Snapshot(root, ref)
    closures = source_closures(snapshot)
    result = {}
    for player in PLAYERS:
        sources = closures[player]
        if not sources:
            raise ValueError(f"No {player} sources found in {ref or 'working tree'}")
        modules = {module_root(path) for path in sources}
        common = set(sources)
        # Compiler/dependency selection is shared, while app versions, Compose
        # UI dependencies and post-R8 sealing metadata are deliberately excluded.
        common.update(path for path in ("build.gradle", "settings.gradle", "gradle/wrapper/gradle-wrapper.properties") if path in snapshot.paths)
        for module in modules:
            common.update(path for path in (module + "/build.gradle", module + "/consumer-rules.pro") if path in snapshot.paths and module != "app-mobile")
            common.update(path for path in snapshot.paths if path.startswith(module + "/libs/") and Path(path).suffix in (".jar", ".aar"))
        if any(module.startswith("third_party/media3/") for module in modules):
            common.update(path for path in ("third_party/media3/module.gradle",) if path in snapshot.paths)
        for abi in ABIS:
            selected = {path for path in common if same_abi(path, abi)}
            for path in snapshot.paths:
                if not same_abi(path, abi):
                    continue
                # Media3 native builds consume C/C++, headers, renderer SDK and
                # provenance as well as the shared objects copied to the plugin.
                if player == "media3" and path.startswith("third_party/libdovi/") and not path.startswith("third_party/libdovi/licenses/"):
                    selected.add(path)
                if player == "media3" and path.startswith("third_party/media3/libraries/"):
                    module = module_root(path)
                    if module in modules and "/src/main/" in path and not SOURCE.search(path):
                        selected.add(path)
                library = Path(path).name
                if re.search(r"/src/(?:main|media3|universal|release)/jniLibs/", path) and library.endswith(".so"):
                    if player == "media3" and re.fullmatch(r"(?:libav.*|libsw.*|libffmpegJNI|librtmp-jni|libkoreDovi)\.so", library):
                        selected.add(path)
                    if player == "ijk" and re.fullmatch(r"(?:libijk.*|libplayer)\.so", library):
                        selected.add(path)
                if player == "ijk" and path == "player/src/main/res/layout/ijk_demo_activity.xml":
                    selected.add(path)
            snapshot.preload(path for path in selected
                             if Path(path).suffix.lower() in TEXT_SUFFIXES or Path(path).name == "CMakeLists.txt")
            result[f"{player}/{abi}"] = {path: snapshot.digest(path, abi) for path in sorted(selected)}
    return result


def fingerprint_plugins(root, ref=None):
    """Return the four stable player/ABI input fingerprints."""
    return {key: hashlib.sha256(json.dumps({"scheme": INPUT_SCHEME, "inputs": inputs},
                                         sort_keys=True, separators=(",", ":")).encode()).hexdigest()
            for key, inputs in collect_inputs(root, ref).items()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path.cwd())
    parser.add_argument("--ref", help="Read an existing Git revision without checking it out")
    parser.add_argument("--output", type=Path)
    parser.add_argument("--include-inputs", action="store_true")
    args = parser.parse_args()
    inputs = collect_inputs(args.root, args.ref)
    plugins = {}
    for key, files in inputs.items():
        fingerprint = hashlib.sha256(json.dumps({"scheme": INPUT_SCHEME, "inputs": files}, sort_keys=True, separators=(",", ":")).encode()).hexdigest()
        plugins[key] = {"fingerprint": fingerprint, "inputCount": len(files)}
        if args.include_inputs:
            plugins[key]["inputs"] = files
    encoded = json.dumps({"scheme": INPUT_SCHEME, "plugins": plugins}, ensure_ascii=False, indent=2) + "\n"
    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(encoded, encoding="utf-8")
    else:
        print(encoded, end="")


if __name__ == "__main__":
    main()
