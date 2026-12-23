#!/usr/bin/env python3
"""Validate a manual release request before starting expensive builds."""
import os
import re
import json
import urllib.error
import urllib.request
from pathlib import Path


def next_build_number(version, refs):
    pattern = re.compile(rf"refs/tags/v{re.escape(version)}-build\.(\d+)")
    numbers = [int(match.group(1)) for ref in refs if (match := pattern.fullmatch(ref))]
    return max(numbers, default=0) + 1


def api_get(url, token):
    request = urllib.request.Request(url, headers={
        "Authorization": "Bearer " + token,
        "Accept": "application/vnd.github+json",
        "X-GitHub-Api-Version": "2022-11-28",
    })
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


def main():
    version = re.search(r"versionName\s+['\"]([^'\"]+)['\"]", Path("app-mobile/build.gradle").read_text(encoding="utf-8")).group(1)
    tag = os.environ.get("RELEASE_TAG", "").strip()
    if not tag:
        refs_url = f"{os.environ['GITHUB_API_URL']}/repos/{os.environ['GITHUB_REPOSITORY']}/git/matching-refs/tags/v{version}-build."
        refs = api_get(refs_url, os.environ["GH_TOKEN"])
        tag = f"v{version}-build.{next_build_number(version, (item['ref'] for item in refs))}"
    if not re.fullmatch(r"[A-Za-z0-9][A-Za-z0-9._-]{0,79}", tag) or ".." in tag or tag.endswith((".", ".lock")):
        raise SystemExit("Tag must be 1-80 letters, digits, dots, underscores or hyphens, without '..' or a trailing dot/.lock")
    endpoint = f"{os.environ['GITHUB_API_URL']}/repos/{os.environ['GITHUB_REPOSITORY']}/git/ref/tags/{tag}"
    try:
        with urllib.request.urlopen(urllib.request.Request(endpoint, headers={
            "Authorization": "Bearer " + os.environ["GH_TOKEN"],
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
        }), timeout=30):
            raise SystemExit(f"Tag {tag} already exists. Choose a new tag; published versions are never overwritten.")
    except urllib.error.HTTPError as error:
        if error.code != 404:
            raise SystemExit(f"Unable to check existing tags: GitHub HTTP {error.code}") from None
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        output.write(f"tag={tag}\n")
    print(f"Building one universal mobile host APK with separately installable runtime plugins for {tag}")


if __name__ == "__main__":
    main()
