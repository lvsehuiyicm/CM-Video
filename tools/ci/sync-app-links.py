#!/usr/bin/env python3
"""Publish Android domain association to the account-level GitHub Pages root."""
import argparse
import json
import os
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import tempfile

FILES = (".nojekyll", ".well-known/assetlinks.json", "index.html", "README.md")


def validate(source):
    missing = [name for name in FILES if not (source / name).is_file()]
    if missing:
        raise ValueError(f"Domain files are missing: {', '.join(missing)}")
    associations = json.loads((source / ".well-known/assetlinks.json").read_text(encoding="utf-8"))
    if not isinstance(associations, list) or not associations:
        raise ValueError("Android domain association must be a nonempty array")
    for item in associations:
        target = item.get("target", {})
        fingerprints = target.get("sha256_cert_fingerprints", [])
        if (item.get("relation") != ["delegate_permission/common.handle_all_urls"]
                or target.get("namespace") != "android_app"
                or target.get("package_name") != "com.koreplay.mobile"
                or not fingerprints
                or any(not re.fullmatch(r"(?:[0-9A-F]{2}:){31}[0-9A-F]{2}", value) for value in fingerprints)):
            raise ValueError("Unexpected Android app association or signing fingerprint")


def sync(repo, source, remote_url=None):
    owner, separator, name = repo.partition("/")
    if not separator or name != f"{owner}.github.io":
        raise ValueError("Domain association must use the owner's account-level Pages repository")
    source = source.resolve()
    validate(source)
    with tempfile.TemporaryDirectory(prefix="koreplay-app-links-") as temporary:
        temporary = Path(temporary)
        environment = os.environ.copy()
        key = environment.pop("PUBLIC_APP_LINKS_DEPLOY_KEY", "")
        if key:
            key_file = temporary / "deploy-key"
            key_file.write_text(key.rstrip() + "\n", encoding="utf-8")
            key_file.chmod(0o600)
            environment["GIT_SSH_COMMAND"] = f"ssh -i {shlex.quote(str(key_file))} -o IdentitiesOnly=yes"
        elif not remote_url:
            raise ValueError("PUBLIC_APP_LINKS_DEPLOY_KEY is required for automatic domain publishing")

        def run(command, check=True):
            return subprocess.run(command, cwd=checkout, env=environment, check=check)

        checkout = temporary / "domain"
        subprocess.run(["git", "clone", "--depth", "1", "--branch", "main", remote_url or f"git@github.com:{repo}.git", str(checkout)], env=environment, check=True)
        for name in FILES:
            destination = checkout / name
            destination.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(source / name, destination)
        run(["git", "add", "--", *FILES])
        if run(["git", "diff", "--cached", "--quiet"], check=False).returncode == 0:
            print("Android domain association is already current")
            return
        run(["git", "config", "user.name", owner])
        run(["git", "config", "user.email", f"{owner}@users.noreply.github.com"])
        run(["git", "commit", "-m", "Update Koreplay Android domain association"])
        run(["git", "push", "origin", "HEAD:main"])
        print(f"Published Android domain association to {repo}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--public-repo", required=True)
    parser.add_argument("--source", type=Path, default=Path("website-domain"))
    parser.add_argument("--remote-url", help=argparse.SUPPRESS)
    args = parser.parse_args()
    sync(args.public_repo, args.source, args.remote_url)


if __name__ == "__main__":
    main()
