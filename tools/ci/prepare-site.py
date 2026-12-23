#!/usr/bin/env python3
"""Assemble public version metadata without exposing restricted installer URLs."""
import argparse
import hashlib
import json
import os
import subprocess
import tempfile
from pathlib import Path
from zipfile import ZipFile


ABIS = ("arm64-v8a", "armeabi-v7a")
def run_gh(*args):
    return subprocess.check_output(["gh", *args], text=True, encoding="utf-8")


def list_releases(repo):
    pages = json.loads(run_gh("api", "--paginate", "--slurp", f"repos/{repo}/releases?per_page=100"))
    return [release for page in pages for release in page]


def asset_index(releases):
    index = {}
    for release in releases:
        for asset in release.get("assets", []):
            index.setdefault(asset["name"], {"tag": release["tag_name"], **asset})
    return index


def host_filename(version):
    return f"Koreplay-mobile-universal-v{version}.apk"


def plugin_filename(identity, abi, version):
    return f"{identity}-{abi}-v{version}.koreplugin"


def required_packages(versions):
    packages = [("host", "all", versions["hostVersion"], host_filename(versions["hostVersion"]), "host")]
    for section, kind in (("plugins", "plugin"), ("extensions", "extension")):
        for identity, plugin in sorted(versions.get(section, {}).items()):
            for abi in ABIS:
                version = plugin["versions"][abi]
                packages.append((identity, abi, version, plugin_filename(identity, abi, version), kind))
    return packages


def extension_metadata(path, identity, abi, version):
    with ZipFile(path) as archive:
        manifest = json.loads(archive.read("plugin.json"))
    expected = {"pluginId": identity, "pluginVersion": version, "kind": "extension", "abis": [abi]}
    mismatched = [key for key, value in expected.items() if manifest.get(key) != value]
    if mismatched:
        raise ValueError(f"Extension package metadata mismatch for {identity}/{abi}: {', '.join(mismatched)}")
    return {
        "name": manifest.get("title") or identity,
        "description": manifest.get("description") or "独立安装的扩展插件。",
        "kind": "extension",
        "mark": identity[:2].upper(),
        "en": identity,
    }


def download_release_asset(repo, tag, name, directory):
    subprocess.run(
        ["gh", "release", "download", tag, "--repo", repo, "--pattern", name, "--dir", str(directory)],
        check=True,
    )
    result = directory / name
    if not result.is_file():
        raise ValueError(f"GitHub did not download expected asset: {name} from {tag}")
    return result


def assemble(repo, tag, site_root, compatibility_report=None):
    releases = list_releases(repo)
    by_tag = {release["tag_name"]: release for release in releases}
    if tag not in by_tag:
        raise ValueError(f"Release not found: {tag}")
    assets = asset_index(releases)
    data_dir = site_root / "data"
    data_dir.mkdir(parents=True, exist_ok=True)

    with tempfile.TemporaryDirectory(prefix="koreplay-site-") as temporary:
        if compatibility_report is not None:
            report_name = "market-compatibility.json"
            asset = next((a for a in by_tag[tag]["assets"] if a["name"] == report_name), None)
            if asset is None:  # Older releases predate compatibility reports.
                compatibility_report.unlink(missing_ok=True)
            else:
                report = download_release_asset(repo, tag, report_name, Path(temporary)).read_bytes()
                if asset.get("digest") != "sha256:" + hashlib.sha256(report).hexdigest():
                    raise ValueError("GitHub digest mismatch for market compatibility report")
                compatibility_report.parent.mkdir(parents=True, exist_ok=True)
                compatibility_report.write_bytes(report)
        state_file = download_release_asset(repo, tag, "mobile-release-state.json", Path(temporary))
        state = json.loads(state_file.read_text(encoding="utf-8"))
        versions = state["versions"]
        packages = required_packages(versions)
        manifest_packages = []
        checksum_lines = []

        for identity, abi, version, name, kind in packages:
            asset = assets.get(name)
            if not asset:
                raise ValueError(f"No published release contains required current package: {name}")
            digest = (asset.get("digest") or "").removeprefix("sha256:")
            if not digest:
                raise ValueError(f"GitHub did not provide a SHA-256 digest for {name}")
            metadata = {}
            if kind == "extension":
                extension_file = download_release_asset(repo, asset["tag"], name, Path(temporary))
                actual_digest = hashlib.sha256(extension_file.read_bytes()).hexdigest()
                if actual_digest != digest:
                    raise ValueError(f"GitHub digest mismatch for extension package: {name}")
                metadata = extension_metadata(extension_file, identity, abi, version)
            checksum_lines.append(f"{digest}  {name}")
            manifest_packages.append({
                "id": identity,
                "abi": abi,
                "version": version,
                **metadata,
                "file": name,
                "size": asset["size"],
                "sha256": digest,
            })

    release = by_tag[tag]
    manifest = {
        "distribution": "restricted",
        "releaseTag": tag,
        "releaseName": release.get("name") or tag,
        "publishedAt": release.get("published_at"),
        "hostVersion": versions["hostVersion"],
        "hostApi": versions["hostApi"],
        "packages": manifest_packages,
        "checksums": "./data/SHA256SUMS",
    }
    (data_dir / "latest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (data_dir / "SHA256SUMS").write_text("\n".join(checksum_lines) + "\n", encoding="utf-8")
    return manifest


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY"), required=not os.environ.get("GITHUB_REPOSITORY"))
    parser.add_argument("--tag", default=os.environ.get("RELEASE_TAG"), required=not os.environ.get("RELEASE_TAG"))
    parser.add_argument("--site-root", type=Path, default=Path("website"))
    parser.add_argument("--compatibility-report", type=Path)
    args = parser.parse_args()
    manifest = assemble(args.repo, args.tag, args.site_root.resolve(), args.compatibility_report)
    print(f"Assembled {len(manifest['packages'])} current packages for {manifest['releaseTag']}")


if __name__ == "__main__":
    main()
