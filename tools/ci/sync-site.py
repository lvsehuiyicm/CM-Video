#!/usr/bin/env python3
"""Copy generated public site files to the dedicated public website repository."""
import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from urllib.parse import quote


def run(command, cwd=None, check=True):
    return subprocess.run(command, cwd=cwd, check=check)


def stamp_build(site_dir, tag):
    """Version asset URLs so a browser never combines cached files from different deploys."""
    digest = hashlib.sha256()
    sources = sorted(
        path for path in site_dir.rglob("*")
        if path.is_file() and ".git" not in path.parts and path.suffix in {".html", ".css", ".js"}
    )
    for path in sources:
        digest.update(path.relative_to(site_dir).as_posix().encode("utf-8"))
        digest.update(path.read_bytes())
    version = quote(f"{tag}-{digest.hexdigest()[:10]}", safe="")

    index = site_dir / "index.html"
    html = index.read_text(encoding="utf-8")
    for asset in ("./styles.css", "./app.js"):
        html = html.replace(f'"{asset}"', f'"{asset}?v={version}"')
    index.write_text(html, encoding="utf-8")
    return version


def sync(public_repo, site_root, tag, remote_url=None, compatibility_report=None):
    if "/" not in public_repo or public_repo.startswith("/") or public_repo.endswith("/"):
        raise ValueError("Public site repository must be in owner/name form")
    site_root = site_root.resolve()
    files = ("index.html", "styles.css", "app.js", "data/latest.json", "data/SHA256SUMS")
    if (site_root / "README.md").is_file():
        files += ("README.md",)
    directories = ("assets",)
    # Keep the public integration and privacy pages alongside the OAuth callback.
    optional_directories = tuple(name for name in ("trakt", "privacy") if (site_root / name).is_dir())
    missing = [name for name in files + directories if not (site_root / name).exists()]
    if missing:
        raise ValueError(f"Generated website files are missing: {', '.join(missing)}")
    catalog = json.loads((site_root / "data/latest.json").read_text(encoding="utf-8"))
    if catalog.get("distribution") != "restricted" or any("url" in package for package in catalog.get("packages", [])):
        raise ValueError("Public website must use restricted metadata without installer URLs")
    with tempfile.TemporaryDirectory(prefix="koreplay-public-site-") as temporary:
        checkout = Path(temporary) / "site"
        remote = remote_url or f"git@github.com:{public_repo}.git"
        run(["git", "clone", "--depth", "1", "--branch", "main", remote, str(checkout)])
        market_files = []
        market = checkout / "market/catalog.json"
        if market.is_file():
            command = [sys.executable, str(Path(__file__).with_name("market-compatibility.py")), "--catalog", str(market)]
            if compatibility_report is not None and compatibility_report.is_file():
                command.extend(["--release-report", str(compatibility_report.resolve())])
            run(command)
            market_files.append("market/catalog.json")

        for name in files:
            source, target = site_root / name, checkout / name
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source, target)
        for name in directories + optional_directories:
            source, target = site_root / name, checkout / name
            if target.exists():
                shutil.rmtree(target)
            shutil.copytree(source, target)

        # The public mirror contains only site code and metadata, never install packages or legacy theme folders.
        for obsolete in ("downloads", "themes"):
            target = checkout / obsolete
            if target.exists():
                shutil.rmtree(target)
            run(["git", "rm", "-rf", "--ignore-unmatch", obsolete], cwd=checkout)
        (checkout / ".nojekyll").write_text("", encoding="utf-8")
        version = stamp_build(checkout, tag)

        run(["git", "add", "--", ".nojekyll", *files, *directories, *optional_directories, *market_files], cwd=checkout)
        changed = run(["git", "diff", "--cached", "--quiet"], cwd=checkout, check=False).returncode != 0
        if not changed:
            print("Public website is already current")
            return

        # 站点提交记在仓库所有者名下，避免贡献者列表里出现机器人
        owner = os.environ.get("GITHUB_REPOSITORY_OWNER") or public_repo.split("/")[0]
        run(["git", "config", "user.name", os.environ.get("PUBLIC_SITE_COMMIT_NAME", owner)], cwd=checkout)
        run(["git", "config", "user.email", os.environ.get("PUBLIC_SITE_COMMIT_EMAIL", f"{owner}@users.noreply.github.com")], cwd=checkout)
        run(["git", "commit", "-m", f"Update Koreplay site for {tag}"], cwd=checkout)
        run(["git", "push", "origin", "HEAD:main"], cwd=checkout)
        print(f"Published public website metadata for {tag} (build {version})")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--public-repo", default=os.environ.get("PUBLIC_SITE_REPOSITORY"), required=not os.environ.get("PUBLIC_SITE_REPOSITORY"))
    parser.add_argument("--site-root", type=Path, default=Path("website"))
    parser.add_argument("--tag", default=os.environ.get("RELEASE_TAG", "unknown"))
    parser.add_argument("--remote-url", help=argparse.SUPPRESS)
    parser.add_argument("--compatibility-report", type=Path)
    args = parser.parse_args()
    sync(args.public_repo, args.site_root, args.tag, args.remote_url, args.compatibility_report)


if __name__ == "__main__":
    main()
