#!/usr/bin/env python3
"""Restore a published component baseline and the exact packages it references."""
import argparse
import base64
import copy
import hashlib
import http.client
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
import zipfile
from datetime import datetime
from pathlib import Path
from urllib.parse import quote, urlsplit


ABIS = ("arm64-v8a", "armeabi-v7a")
STATE_ASSET = "mobile-release-state.json"
SHA256 = re.compile(r"[0-9a-f]{64}")
COMMIT = re.compile(r"[0-9a-f]{40}")
VERSION = re.compile(r"\d+\.\d+\.\d+")
IDENTITY = re.compile(r"[a-z][a-z0-9]{0,39}")


def require(condition, message):
    if not condition:
        raise ValueError(message)


class NoCredentialRedirect(urllib.request.HTTPRedirectHandler):
    """Release assets redirect to signed storage URLs; never forward the API token."""

    def redirect_request(self, request, fp, code, message, headers, new_url):
        require(urlsplit(new_url).scheme == "https", "GitHub asset redirect must use HTTPS")
        redirected = super().redirect_request(request, fp, code, message, headers, new_url)
        if redirected is not None and urlsplit(request.full_url).netloc != urlsplit(new_url).netloc:
            redirected.remove_header("Authorization")
        return redirected


class GitHub:
    def __init__(self, repository, token, api_url="https://api.github.com", opener=None, sleep=None):
        require(isinstance(repository, str) and re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", repository),
                "GITHUB_REPOSITORY must be owner/repository")
        require(bool(token), "GH_TOKEN is required to restore published packages")
        endpoint = urlsplit(api_url)
        require(endpoint.scheme == "https" and endpoint.netloc and not endpoint.username and not endpoint.password
                and not endpoint.query and not endpoint.fragment, "GITHUB_API_URL must be an HTTPS API endpoint")
        self.repository = repository
        self.api_url = api_url.rstrip("/")
        self.token = token
        self.opener = opener or urllib.request.build_opener(NoCredentialRedirect())
        self.sleep = sleep or time.sleep

    def retry(self, action, description):
        """Retry transient transport failures, never invalid state or authentication."""
        for attempt in range(3):
            delay = 2 ** attempt
            try:
                return action()
            except urllib.error.HTTPError as error:
                headers = error.headers or {}
                temporary = error.code in (408, 425, 429, 500, 502, 503, 504) or (
                    error.code == 403 and (headers.get("Retry-After") or headers.get("X-RateLimit-Remaining") == "0"))
                if not temporary or attempt == 2:
                    raise ValueError(f"{description}: GitHub HTTP {error.code}") from None
                try:
                    delay = min(30, max(delay, int(headers.get("Retry-After", delay))))
                except (TypeError, ValueError):
                    pass
                if error.fp is not None:
                    error.close()
            except (urllib.error.URLError, TimeoutError, OSError, http.client.HTTPException):
                if attempt == 2:
                    raise ValueError(f"{description}: network failed after 3 attempts") from None
            self.sleep(delay)

    def open(self, route, accept="application/vnd.github+json"):
        require(route.startswith("/repos/" + self.repository + "/"), "Unexpected GitHub API route")
        request = urllib.request.Request(self.api_url + route, headers={
            "Authorization": "Bearer " + self.token,
            "Accept": accept,
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "Koreplay-release-baseline",
        })
        return self.opener.open(request, timeout=120)

    def get(self, route):
        def read():
            with self.open(route) as response:
                try:
                    return json.load(response)
                except (UnicodeError, json.JSONDecodeError):
                    raise ValueError("GitHub API returned invalid JSON") from None
        return self.retry(read, "GitHub API request failed")

    def version_seed(self, commit):
        response = self.get(f"/repos/{self.repository}/contents/tools/plugin-api/versions.json?ref={commit}")
        require(isinstance(response, dict) and response.get("encoding") == "base64"
                and isinstance(response.get("content"), str), "Historical version declarations are unavailable")
        try:
            return json.loads(base64.b64decode(response["content"]))
        except (ValueError, UnicodeError, json.JSONDecodeError):
            raise ValueError("Historical version declarations are invalid") from None

    def releases(self):
        result = []
        page = 1
        while True:
            entries = self.get(f"/repos/{self.repository}/releases?per_page=100&page={page}")
            require(isinstance(entries, list), "GitHub releases response must be a list")
            for entry in entries:
                validate_release(entry)
            result.extend(entries)
            if len(entries) < 100:
                return sorted(result, key=release_time, reverse=True)
            page += 1

    def tag_commit(self, tag):
        reference = self.get(f"/repos/{self.repository}/git/ref/tags/{quote(tag, safe='')}")
        require(isinstance(reference, dict), "Invalid release tag reference")
        target = reference.get("object")
        seen = set()
        while True:
            require(isinstance(target, dict) and isinstance(target.get("sha"), str)
                    and COMMIT.fullmatch(target["sha"]), "Release tag has an invalid Git object")
            sha = target["sha"]
            if target.get("type") == "commit":
                return sha
            require(target.get("type") == "tag", "Release tag does not point to a commit")
            require(sha not in seen and len(seen) < 20, "Release tag contains a tag cycle or excessive nesting")
            seen.add(sha)
            annotated = self.get(f"/repos/{self.repository}/git/tags/{sha}")
            require(isinstance(annotated, dict), "Invalid annotated release tag")
            target = annotated.get("object")

    def download(self, asset, destination):
        validate_asset(asset)
        expected = asset_digest(asset)

        def transfer():
            digest = hashlib.sha256()
            count = 0
            with self.open(f"/repos/{self.repository}/releases/assets/{asset['id']}",
                           "application/octet-stream") as response, destination.open("wb") as output:
                for chunk in iter(lambda: response.read(1024 * 1024), b""):
                    output.write(chunk)
                    digest.update(chunk)
                    count += len(chunk)
            if count != asset["size"]:
                raise http.client.IncompleteRead(b"", max(0, asset["size"] - count))
            require(not expected or digest.hexdigest() == expected, f"Release asset SHA-256 mismatch: {asset['name']}")

        try:
            self.retry(transfer, f"Unable to download release asset {asset['name']}")
        except (ValueError, OSError):
            destination.unlink(missing_ok=True)
            raise


def asset_digest(asset):
    value = asset.get("digest")
    if value is None or value == "":
        return None
    require(isinstance(value, str) and value.startswith("sha256:") and SHA256.fullmatch(value[7:]),
            f"Invalid GitHub asset digest: {asset.get('name', '<unnamed>')}")
    return value[7:]


def validate_asset(asset):
    require(isinstance(asset, dict), "Invalid GitHub release asset")
    name = asset.get("name")
    require(isinstance(name, str) and name and Path(name).name == name and "/" not in name and "\\" not in name
            and not any(ord(character) < 32 for character in name), "Unsafe GitHub release asset name")
    require(type(asset.get("id")) is int and asset["id"] > 0 and type(asset.get("size")) is int
            and asset["size"] >= 0, f"Invalid GitHub release asset metadata: {name}")


def validate_release(release):
    require(isinstance(release, dict) and isinstance(release.get("tag_name"), str) and release["tag_name"]
            and not any(ord(character) < 32 for character in release["tag_name"]), "Invalid GitHub release")
    require(type(release.get("draft")) is bool and isinstance(release.get("assets"), list),
            "Invalid GitHub release metadata")
    names = []
    for asset in release["assets"]:
        validate_asset(asset)
        names.append(asset["name"])
    require(len(names) == len(set(names)), f"Duplicate release assets in {release['tag_name']}")
    release_time(release)


def release_time(release):
    value = release.get("published_at") or release.get("created_at")
    require(isinstance(value, str), "GitHub release has no publication timestamp")
    try:
        timestamp = datetime.fromisoformat(value.replace("Z", "+00:00"))
    except ValueError:
        raise ValueError("GitHub release has an invalid publication timestamp") from None
    require(timestamp.tzinfo is not None, "GitHub release timestamp has no timezone")
    return timestamp


def is_toolchain(release):
    names = {asset["name"] for asset in release["assets"]}
    product_assets = any(name.endswith((".apk", ".koreplugin")) or name == STATE_ASSET for name in names)
    return release["tag_name"].startswith("toolchain-") or (
        not product_assets and any(name.startswith("koreplay-ollvm-") for name in names))


def is_product(release):
    if release["draft"] or is_toolchain(release):
        return False
    return bool(re.match(r"v?\d+\.\d+\.\d+(?:[.-]|$)", release["tag_name"])) or any(
        asset["name"].endswith((".apk", ".koreplugin"))
        or asset["name"] in (STATE_ASSET, "release.json") for asset in release["assets"])


def select_baseline(releases):
    products = sorted((release for release in releases if is_product(release)), key=release_time, reverse=True)
    for release in products:
        if any(asset["name"] == STATE_ASSET for asset in release["assets"]):
            return release
    require(not products, "Published product releases exist but no component state is available; refusing to reset versions")
    return None


def normalize_state(payload, version_seed=None):
    """Recover redundant legacy fields from their recorded values, never reset versions."""
    require(isinstance(payload, dict), "Release state must be an object")
    if isinstance(payload.get("baseline"), dict) and isinstance(payload.get("versions"), dict):
        result = copy.deepcopy(payload)
    else:
        require(isinstance(version_seed, dict) and isinstance(payload.get("plugins"), dict),
                "Legacy release state needs version declarations from its published source commit")
        result = {"baseline": copy.deepcopy(payload), "versions": copy.deepcopy(version_seed)}
        result["versions"]["hostVersion"] = payload.get("hostVersion")
        for key, entry in payload["plugins"].items():
            require(isinstance(key, str) and key.count("/") == 1 and isinstance(entry, dict), "Invalid legacy component")
            identity, abi = key.split("/")
            section = "plugins" if identity in result["versions"].get("plugins", {}) else "extensions"
            declaration = result["versions"].get(section, {}).get(identity)
            require(isinstance(declaration, dict) and isinstance(declaration.get("versions"), dict),
                    f"Historical version declaration is missing for {identity}")
            declaration["versions"][abi] = entry.get("version")
    versions, previous = result["versions"], result["baseline"]
    require(isinstance(previous.get("plugins"), dict), "Invalid baseline plugin inventory")
    previous.setdefault("hostVersion", versions.get("hostVersion"))
    if previous.get("sourceCommit") in (None, ""):
        previous.pop("sourceCommit", None)
    for section in ("plugins", "extensions"):
        entries = versions.get(section, {})
        require(isinstance(entries, dict), f"Invalid baseline {section}")
        for identity, component in entries.items():
            require(isinstance(component, dict) and isinstance(component.get("versions"), dict), "Invalid component versions")
            for abi, version in component["versions"].items():
                entry = previous.get("plugins", {}).get(f"{identity}/{abi}")
                if isinstance(entry, dict):
                    entry.setdefault("version", version)
    return result


def required_packages(payload):
    require(isinstance(payload, dict) and isinstance(payload.get("versions"), dict)
            and isinstance(payload.get("baseline"), dict), "Release state must contain versions and baseline objects")
    versions, baseline = payload["versions"], payload["baseline"]
    require(isinstance(versions.get("hostVersion"), str) and VERSION.fullmatch(versions["hostVersion"]),
            "Invalid baseline host version")
    require(baseline.get("hostVersion") == versions["hostVersion"], "Baseline host version disagrees with versions")
    require(isinstance(baseline.get("hostFingerprint"), str) and SHA256.fullmatch(baseline["hostFingerprint"]),
            "Invalid baseline host fingerprint")
    require(isinstance(versions.get("plugins"), dict) and versions["plugins"] and isinstance(baseline.get("plugins"), dict),
            "Release state has no plugin inventory")
    require(type(versions.get("hostApi")) is int and versions["hostApi"] > 0, "Invalid baseline host API")
    if "sourceCommit" in baseline:
        require(isinstance(baseline["sourceCommit"], str) and COMMIT.fullmatch(baseline["sourceCommit"]),
                "Invalid baseline source commit")
    packages = {}
    for section in ("plugins", "extensions"):
        entries = versions.get(section, {})
        require(isinstance(entries, dict), f"Invalid baseline {section}")
        for identity, info in sorted(entries.items()):
            require(isinstance(identity, str) and IDENTITY.fullmatch(identity) and isinstance(info, dict)
                    and isinstance(info.get("versions"), dict), "Invalid baseline plugin declaration")
            require(set(info["versions"]) == set(ABIS), f"Incomplete ABI versions for {identity}")
            if section == "plugins":
                require(type(info.get("api")) is int and info["api"] > 0, f"Invalid plugin API for {identity}")
            else:
                # Version reservations can outlive optional extensions. Only
                # components actually present in the state were published.
                if not any(f"{identity}/{abi}" in baseline["plugins"] for abi in ABIS):
                    continue
                require(type(versions.get("extensionApi")) is int and versions["extensionApi"] > 0,
                        "Invalid baseline extension API")
            for abi in ABIS:
                key, version = f"{identity}/{abi}", info["versions"][abi]
                require(key not in packages, f"Duplicate baseline component: {key}")
                require(isinstance(version, str) and VERSION.fullmatch(version), f"Invalid version for {key}")
                entry = baseline["plugins"].get(key)
                require(isinstance(entry, dict) and entry.get("version") == version,
                        f"Baseline version disagrees with versions for {key}")
                require(isinstance(entry.get("fingerprint"), str) and SHA256.fullmatch(entry["fingerprint"]),
                        f"Invalid baseline fingerprint for {key}")
                packages[key] = {"identity": identity, "abi": abi, "version": version,
                                 "name": f"{identity}-{abi}-v{version}.koreplugin"}
    require(set(packages) == set(baseline["plugins"]), "Baseline plugin inventory disagrees with versions")
    return packages


def find_packages(releases, packages):
    assets = {}
    required_names = {package["name"] for package in packages.values()}
    for release in sorted(releases, key=release_time, reverse=True):
        if release["draft"] or is_toolchain(release):
            continue
        for asset in release["assets"]:
            if asset["name"] not in required_names:
                continue
            previous = assets.get(asset["name"])
            if previous:
                old_digest, new_digest = asset_digest(previous), asset_digest(asset)
                require(previous["size"] == asset["size"] and (not old_digest or not new_digest or old_digest == new_digest),
                        f"Published component version has conflicting assets: {asset['name']}")
                if not old_digest and new_digest:
                    assets[asset["name"]] = asset
            else:
                assets[asset["name"]] = asset
    missing = sorted(required_names - set(assets))
    require(not missing, "Missing published baseline packages: " + ", ".join(missing))
    return {key: assets[package["name"]] for key, package in packages.items()}


def validate_package(path, package):
    try:
        with zipfile.ZipFile(path) as archive:
            names = archive.namelist()
            require(len(names) == len(set(names)) and {"plugin.json", "plugin.sig", "payload.kpg"} <= set(names),
                    f"Invalid published plugin archive: {path.name}")
            require(archive.getinfo("plugin.json").file_size <= 8 * 1024 * 1024, "Published plugin manifest is too large")
            manifest = json.loads(archive.read("plugin.json"))
    except (zipfile.BadZipFile, KeyError, UnicodeError, json.JSONDecodeError):
        raise ValueError(f"Invalid published plugin package: {path.name}") from None
    require(isinstance(manifest, dict) and manifest.get("pluginId") == package["identity"]
            and manifest.get("pluginVersion") == package["version"] and manifest.get("abis") == [package["abi"]],
            f"Published plugin identity or version mismatch: {path.name}")
    content = manifest.get("contentSha256")
    require(content is None or (isinstance(content, str) and SHA256.fullmatch(content)),
            f"Published plugin content digest is invalid: {path.name}")
    return manifest


def run_mobile_release(root, dist, command, state_file=None):
    arguments = [sys.executable, str(root / "tools/ci/mobile-release.py"), command,
                 "--root", str(root), "--dist", str(dist)]
    if state_file is not None:
        arguments.extend(("--state-file", str(state_file)))
    subprocess.run(arguments, check=True)


def supported_ui(root, dist, published, client=None):
    """Keep the supported UI originals even when the versioning baseline moves."""
    policy = json.loads((root / "tools/plugin-api/supported-ui.json").read_text(encoding="utf-8"))
    version, pins = policy["version"], policy["sha256"]
    require(VERSION.fullmatch(version) and set(pins) == set(ABIS) and all(SHA256.fullmatch(v) for v in pins.values()),
            "Invalid supported UI policy")
    cache = dist / "supported-ui"
    cache.mkdir(parents=True, exist_ok=True)
    assets = None
    paths = []
    for abi, pin in pins.items():
        name = f"ui-{abi}-v{version}.koreplugin"
        target = cache / name
        matches = lambda path: path.is_file() and hashlib.sha256(path.read_bytes()).hexdigest() == pin
        if not matches(target):
            with tempfile.TemporaryDirectory(dir=cache) as temporary:
                staged = Path(temporary) / name
                if matches(published / name):
                    staged.write_bytes((published / name).read_bytes())
                else:
                    require(client is not None, f"Missing original supported UI: {name}. Restore {policy['release']} or cache it in {cache}.")
                    if assets is None:
                        tag = quote(policy["release"], safe="")
                        release = client.get(f"/repos/{client.repository}/releases/tags/{tag}")
                        assets = {a["name"]: a for a in release["assets"]}
                    require(name in assets, f"Supported UI is missing from {policy['release']}: {name}")
                    client.download(assets[name], staged)
                require(matches(staged), f"Supported UI digest mismatch: {name}")
                staged.replace(target)
        paths.append(target)
    return paths


def restore(client, root, dist, published, with_host=False):
    root, dist, published = root.resolve(), dist.resolve(), published.resolve()
    releases = client.releases()
    selected = select_baseline(releases)
    published.mkdir(parents=True, exist_ok=True)
    if selected is None:
        require(not any(published.glob("*.koreplugin")), "Fresh baseline package directory must be empty")
        run_mobile_release(root, dist, "initialize-state")
        return {"baseline_tag": "", "baseline_commit": "", "baseline_source_commit": "",
                "initialized": "true", "published_dir": str(published), "requires_content_digests": "false"}
    tag_commit = client.tag_commit(selected["tag_name"])
    asset = next(asset for asset in selected["assets"] if asset["name"] == STATE_ASSET)
    with tempfile.TemporaryDirectory(prefix="koreplay-baseline-", dir=published.parent) as temporary:
        folder = Path(temporary)
        state_file = folder / STATE_ASSET
        client.download(asset, state_file)
        try:
            payload = json.loads(state_file.read_text(encoding="utf-8"))
        except (UnicodeError, json.JSONDecodeError):
            raise ValueError("Published release state contains invalid JSON") from None
        version_seed = None if isinstance(payload, dict) and "versions" in payload else client.version_seed(tag_commit)
        payload = normalize_state(payload, version_seed)
        packages = required_packages(payload)
        payload["baseline"].setdefault("sourceCommit", tag_commit)
        package_assets = find_packages(releases, packages)
        requires_content_digests = payload["baseline"].get("fingerprintScheme") != "content-v1"
        expected_names = {package["name"] for package in packages.values()}
        unexpected = sorted(path.name for path in published.glob("*.koreplugin") if path.name not in expected_names)
        require(not unexpected, "Published baseline directory has stale packages: " + ", ".join(unexpected))
        for key, package in packages.items():
            path = folder / package["name"]
            client.download(package_assets[key], path)
            manifest = validate_package(path, package)
            requires_content_digests |= manifest.get("contentSha256") is None
        if with_host:
            name = f"Koreplay-mobile-universal-v{payload['versions']['hostVersion']}.apk"
            host = next((a for a in selected["assets"] if a["name"] == name), None)
            if host is None:
                history = [r for r in releases if release_time(r) <= release_time(selected)]
                host = find_packages(history, {"host": {"name": name}})["host"]
            client.download(host, folder / name)
            expected_names.add(name)
        state_file.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        run_mobile_release(root, dist, "restore-state", state_file)
        for name in sorted(expected_names):
            (folder / name).replace(published / name)
    return {"baseline_tag": selected["tag_name"], "baseline_commit": tag_commit,
            "baseline_source_commit": payload["baseline"]["sourceCommit"], "initialized": "false",
            "published_dir": str(published), "requires_content_digests": str(requires_content_digests).lower()}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    parser.add_argument("--dist", type=Path, default=Path("dist"))
    parser.add_argument("--published", type=Path, default=Path("build/published-plugins"))
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY", ""))
    arguments = parser.parse_args()
    client = GitHub(arguments.repo, os.environ.get("GH_TOKEN", ""),
                    os.environ.get("GITHUB_API_URL", "https://api.github.com"))
    result = restore(client, arguments.root, arguments.dist, arguments.published, with_host=True)
    supported_ui(arguments.root.resolve(), arguments.dist.resolve(), arguments.published.resolve(), client)
    output_file = os.environ.get("GITHUB_OUTPUT")
    if output_file:
        with open(output_file, "a", encoding="utf-8") as output:
            for key, value in result.items():
                require(not any(character in value for character in "\r\n"), "Invalid workflow output value")
                output.write(f"{key}={value}\n")
    print(json.dumps(result, ensure_ascii=False))


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        raise SystemExit(f"Release baseline restoration failed: {error}") from None
