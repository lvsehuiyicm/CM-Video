#!/usr/bin/env python3
"""Validate one universal host APK and its separately published runtime plugins."""
import hashlib
import json
import os
import re
import importlib.util
from pathlib import Path

_spec = importlib.util.spec_from_file_location("verify_protection", Path(__file__).with_name("verify-protection.py"))
verification = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(verification)


FLAVOR = "universal"
ABIS = ["arm64-v8a", "armeabi-v7a"]
PLUGINS = {"ui", "java", "python", "quickjs", "node", "media3", "ijk"}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main():
    tag = os.environ.get("RELEASE_TAG", "")
    commit = os.environ.get("GITHUB_SHA", "")
    require(
        re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,79}", tag)
        and ".." not in tag
        and not tag.endswith((".", ".lock")),
        "RELEASE_TAG must be 1-80 letters, digits, dots, underscores or hyphens, "
        "without '..' or a trailing dot/.lock",
    )
    require(re.fullmatch(r"[0-9a-f]{40}", commit), "GITHUB_SHA must be the full 40-character commit SHA")

    dist = Path("dist")
    require(dist.is_dir() and not dist.is_symlink(), "dist must be a regular directory")
    all_paths = sorted(dist.rglob("*"), key=lambda path: path.as_posix())
    for path in all_paths:
        require(not path.is_symlink(), f"Symlinks are not allowed in dist: {path}")
        if path.is_dir():
            require(path == dist / "plugins" or
                    (path.parent == dist / "plugins" and path.name in PLUGINS) or
                    (path.parent.parent == dist / "plugins" and path.parent.name in PLUGINS and path.name in ABIS),
                    f"Unexpected release directory: {path.relative_to(dist)}")
        else:
            require(not any(char in path.name for char in "\r\n\\"),
                    f"Unsafe release asset filename: {path.name!r}")

    files = [path for path in all_paths if path.is_file()]
    top_files = [path for path in files if path.parent == dist]
    apk_files = [path for path in top_files if path.suffix.lower() == ".apk"]
    report_files = [path for path in top_files if path.name.lower().endswith(".apk.json")]
    filename = f"Koreplay-mobile-{FLAVOR}-{tag}.apk"
    require([path.name for path in apk_files] == [filename], "dist must contain exactly the universal host APK")
    require([path.name for path in report_files] == [f"{filename}.json"], "Universal APK validation report is missing")

    plugin_paths = [path for path in files if path.suffix == ".koreplugin"]
    require({(path.parent.parent.name, path.parent.name) for path in plugin_paths} ==
            {(identity, abi) for identity in PLUGINS for abi in ABIS}, "Plugin directories are incomplete or unexpected")
    require(len(plugin_paths) == len(PLUGINS) * len(ABIS), "Each plugin must have one package per ABI")
    require(all(path.parent.parent.parent == dist / "plugins" and
                path.stem == f"{path.parent.parent.name}-{path.parent.name}" for path in plugin_paths),
            "Each plugin package must be stored in its own named directory")
    for required in (f"Koreplay-{tag}-source.zip", "LICENSE", "NOTICE"):
        path = dist / required
        require(path.is_file() and path.stat().st_size > 0, f"Required release asset is missing or empty: {required}")

    try:
        report = json.loads(report_files[0].read_text(encoding="utf-8"))
    except (UnicodeError, json.JSONDecodeError) as error:
        raise ValueError(f"Invalid APK validation report: {error}") from error
    require(isinstance(report, dict), "APK validation report must be a JSON object")
    require(report.get("file") == filename and report.get("flavor") == FLAVOR, "APK report does not describe the universal host")
    require(report.get("application_id") == "com.koreplay.mobile", "Unexpected Android application ID")
    require(report.get("commit") == commit, "APK report commit does not match GITHUB_SHA")
    require(report.get("abis") == ABIS, f"Universal APK must support both ARM ABIs: {ABIS}")
    expected_plugin_paths = sorted(path.relative_to(dist / "plugins").as_posix() for path in plugin_paths)
    require(report.get("plugin_packages") == expected_plugin_paths, "APK report plugin list does not match packaged plugins")

    version_name = report.get("version_name")
    version_code = report.get("version_code")
    require(isinstance(version_name, str) and version_name.strip()
            and not any(char in version_name for char in "\r\n`"), "Invalid version_name")
    require(type(version_code) is int and version_code > 0, "version_code must be a positive integer")
    certificate = report.get("signing_certificate_sha256")
    require(isinstance(certificate, str) and re.fullmatch(r"[0-9a-f]{64}", certificate),
            "Missing or invalid signing certificate SHA-256")
    apk_path = dist / filename
    require(apk_path.stat().st_size > 0, "Universal APK is empty")
    digest = sha256(apk_path)
    require(report.get("sha256") == digest, "APK SHA-256 does not match its validation report")
    catalog = verification.verify_protection(apk_path, certificate)
    checksums = {item["file"]: item["sha256"] for item in report.get("plugin_checksums", [])}
    require(set(checksums) == set(expected_plugin_paths), "Plugin checksum report is incomplete")
    for path in plugin_paths:
        require(checksums[path.relative_to(dist / "plugins").as_posix()] == sha256(path), "Plugin checksum changed")
        plugin = verification.verify_plugin_package(path, certificate)
        require((plugin["pluginId"], plugin["abis"][0]) == (path.parent.parent.name, path.parent.name), "Plugin identity does not match its directory")
        verification.match_plugin_catalog(plugin, catalog)

    checksum_lines = []
    for path in files:
        if path.name != "SHA256SUMS":
            checksum_lines.append(f"{sha256(path)}  {path.relative_to(dist).as_posix()}\n")
    (dist / "SHA256SUMS").write_text("".join(checksum_lines), encoding="utf-8")

    notes = [
        f"Android 手机端版本 `{version_name}`（versionCode `{version_code}`）。\n\n",
        f"本次只提供一个本体安装包，兼容 ARM32 和 ARM64：`{filename}`。\n\n",
        "运行环境和播放器按需从独立插件目录下载并导入：\n\n",
        "| 插件 | 发布文件 |\n",
        "| --- | --- |\n",
    ]
    for path in sorted(plugin_paths):
        notes.append(f"| {path.parent.parent.name} · {path.parent.name} | `{path.relative_to(dist).as_posix()}` |\n")
    notes.extend([
        "\n本体与所有插件使用同一发行签名。插件目录中的每个文件都可单独下发和安装。\n\n",
        f"源码提交：`{commit}`\n\n",
        f"签名证书 SHA-256：`{certificate}`\n\n",
        "`SHA256SUMS` 包含本体、插件、校验报告、源码归档及许可证文件的 SHA-256 校验值。\n",
    ])
    Path("release-notes.md").write_text("".join(notes), encoding="utf-8")
    print(f"Verified one universal ARM32/ARM64 host APK and {len(plugin_paths)} standalone plugins for {tag}")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError) as error:
        raise SystemExit(f"Release validation failed: {error}") from None
