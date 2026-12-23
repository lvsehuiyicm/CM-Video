#!/usr/bin/env python3
import importlib.util
import hashlib
import json
import subprocess
import tempfile
import unittest
import zipfile
from pathlib import Path
from unittest.mock import patch


spec = importlib.util.spec_from_file_location("prepare_site", Path(__file__).with_name("prepare-site.py"))
prepare_site = importlib.util.module_from_spec(spec)
spec.loader.exec_module(prepare_site)
sync_spec = importlib.util.spec_from_file_location("sync_site", Path(__file__).with_name("sync-site.py"))
sync_site = importlib.util.module_from_spec(sync_spec)
sync_spec.loader.exec_module(sync_site)


class PublicDownloadCatalogTests(unittest.TestCase):
    def test_catalog_includes_one_host_and_every_plugin_architecture(self):
        versions = {
            "hostVersion": "1.0.0",
            "plugins": {"python": {"versions": {"arm64-v8a": "1.2.0", "armeabi-v7a": "1.1.0"}}},
            "extensions": {"zhuiju": {"versions": {"arm64-v8a": "1.0.0", "armeabi-v7a": "1.0.0"}}},
        }
        packages = prepare_site.required_packages(versions)
        self.assertEqual(packages, [
            ("host", "all", "1.0.0", "Koreplay-mobile-universal-v1.0.0.apk", "host"),
            ("python", "arm64-v8a", "1.2.0", "python-arm64-v8a-v1.2.0.koreplugin", "plugin"),
            ("python", "armeabi-v7a", "1.1.0", "python-armeabi-v7a-v1.1.0.koreplugin", "plugin"),
            ("zhuiju", "arm64-v8a", "1.0.0", "zhuiju-arm64-v8a-v1.0.0.koreplugin", "extension"),
            ("zhuiju", "armeabi-v7a", "1.0.0", "zhuiju-armeabi-v7a-v1.0.0.koreplugin", "extension"),
        ])

    def test_extension_metadata_is_discovered_from_package_and_validated(self):
        with tempfile.TemporaryDirectory() as temporary:
            package = Path(temporary) / "extension.koreplugin"
            manifest = {
                "pluginId": "calendarx", "pluginVersion": "2.3.0", "kind": "extension",
                "abis": ["arm64-v8a"], "title": "日历扩展", "description": "提供日历功能",
            }
            with zipfile.ZipFile(package, "w") as archive:
                archive.writestr("plugin.json", json.dumps(manifest, ensure_ascii=False))
            self.assertEqual(prepare_site.extension_metadata(package, "calendarx", "arm64-v8a", "2.3.0"), {
                "name": "日历扩展", "description": "提供日历功能", "kind": "extension",
                "mark": "CA", "en": "calendarx",
            })
            with self.assertRaisesRegex(ValueError, "pluginId"):
                prepare_site.extension_metadata(package, "other", "arm64-v8a", "2.3.0")

    def test_catalog_reads_new_extension_from_its_original_release(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            versions = {
                "hostVersion": "1.0.1", "hostApi": 1, "plugins": {},
                "extensions": {"calendarx": {"versions": {abi: "2.3.0" for abi in prepare_site.ABIS}}},
            }
            state_file = root / "mobile-release-state.json"
            state_file.write_text(json.dumps({"versions": versions}), encoding="utf-8")
            releases = [
                {"tag_name": "v-new", "assets": []},
                {"tag_name": "v-old", "assets": []},
            ]
            downloads = {("v-new", state_file.name): state_file}
            for identity, abi, version, name, kind in prepare_site.required_packages(versions):
                payload = root / name
                if kind == "extension":
                    manifest = {
                        "pluginId": identity, "pluginVersion": version, "kind": kind,
                        "abis": [abi], "title": "日历扩展", "description": "提供日历功能",
                    }
                    with zipfile.ZipFile(payload, "w") as archive:
                        archive.writestr("plugin.json", json.dumps(manifest))
                    downloads[("v-old", name)] = payload
                else:
                    payload.write_bytes(b"host")
                releases[1]["assets"].append({
                    "name": name, "size": payload.stat().st_size,
                    "digest": "sha256:" + hashlib.sha256(payload.read_bytes()).hexdigest(),
                })

            with patch.object(prepare_site, "list_releases", return_value=releases), patch.object(
                prepare_site, "download_release_asset",
                side_effect=lambda repo, tag, name, directory: downloads[(tag, name)],
            ) as download:
                catalog = prepare_site.assemble("owner/repo", "v-new", root / "site")
                extensions = [pkg for pkg in catalog["packages"] if pkg["id"] == "calendarx"]
                self.assertEqual(len(extensions), 2)
                self.assertTrue(all(pkg["name"] == "日历扩展" for pkg in extensions))
                self.assertTrue(all(pkg["kind"] == "extension" for pkg in extensions))
                self.assertEqual(catalog["distribution"], "restricted")
                self.assertTrue(all("url" not in pkg and "releaseTag" not in pkg for pkg in catalog["packages"]))
                self.assertEqual(download.call_count, 3)
                saved = json.loads((root / "site/data/latest.json").read_text(encoding="utf-8"))
                self.assertEqual(saved, catalog)
                releases[1]["assets"][1]["digest"] = "sha256:" + "0" * 64
                with self.assertRaisesRegex(ValueError, "digest mismatch"):
                    prepare_site.assemble("owner/repo", "v-new", root / "bad-site")

    def test_asset_index_prefers_newest_release_order(self):
        releases = [
            {"tag_name": "v1.0.1", "assets": [{"name": "a.apk", "browser_download_url": "private-a"}]},
            {"tag_name": "v1.0.0", "assets": [{"name": "a.apk"}, {"name": "b.zip"}]},
        ]
        index = prepare_site.asset_index(releases)
        self.assertEqual(index["a.apk"]["tag"], "v1.0.1")
        self.assertEqual(index["a.apk"]["browser_download_url"], "private-a")
        self.assertEqual(index["b.zip"]["tag"], "v1.0.0")

    def test_sync_publishes_site_metadata_without_install_packages(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            bare = root / "site.git"
            seed = root / "seed"
            subprocess.run(["git", "init", "--bare", "--initial-branch=main", str(bare)], check=True, capture_output=True)
            subprocess.run(["git", "init", "--initial-branch=main", str(seed)], check=True, capture_output=True)
            (seed / "index.html").write_text("old", encoding="utf-8")
            (seed / "themes" / "studio").mkdir(parents=True)
            (seed / "themes" / "studio" / "index.js").write_text("legacy", encoding="utf-8")
            subprocess.run(["git", "-C", str(seed), "add", "index.html", "themes/studio/index.js"], check=True)
            subprocess.run(["git", "-C", str(seed), "-c", "user.name=test", "-c", "user.email=test@example.com", "commit", "-m", "seed"], check=True, capture_output=True)
            subprocess.run(["git", "-C", str(seed), "remote", "add", "origin", str(bare)], check=True)
            subprocess.run(["git", "-C", str(seed), "push", "origin", "main"], check=True, capture_output=True)

            site = root / "website"
            (site / "assets").mkdir(parents=True)
            (site / "data").mkdir()
            (site / "downloads").mkdir()
            for name in ("index.html", "styles.css", "app.js"):
                (site / name).write_text(name, encoding="utf-8")
            (site / "assets" / "icon.png").write_bytes(b"icon")
            (site / "data" / "latest.json").write_text('{"distribution":"restricted","packages":[]}', encoding="utf-8")
            (site / "data" / "SHA256SUMS").write_text("hash  private.apk\n", encoding="utf-8")
            (site / "downloads" / "private.apk").write_bytes(b"must stay private")
            (site / "privacy").mkdir()
            (site / "privacy" / "index.html").write_text("Privacy information", encoding="utf-8")
            (site / "trakt" / "callback").mkdir(parents=True)
            (site / "trakt" / "index.html").write_text("Trakt integration", encoding="utf-8")
            (site / "trakt" / "callback" / "index.html").write_text("OAuth callback", encoding="utf-8")

            sync_site.sync("owner/site", site, "v1", str(bare))
            files = subprocess.check_output(["git", f"--git-dir={bare}", "ls-tree", "-r", "--name-only", "main"], text=True).splitlines()
            self.assertIn("data/latest.json", files)
            self.assertIn("assets/icon.png", files)
            self.assertNotIn("themes/studio/index.js", files)
            self.assertIn("privacy/index.html", files)
            self.assertIn("trakt/index.html", files)
            self.assertIn("trakt/callback/index.html", files)
            self.assertNotIn("downloads/private.apk", files)
            (site / "data" / "latest.json").write_text(
                '{"distribution":"restricted","packages":[{"url":"https://example.com/private.apk"}]}',
                encoding="utf-8",
            )
            with patch.object(sync_site, "run") as run, self.assertRaisesRegex(ValueError, "without installer URLs"):
                sync_site.sync("owner/site", site, "v2", str(bare))
            run.assert_not_called()

    def test_stamp_build_versions_every_entry_asset(self):
        with tempfile.TemporaryDirectory() as temporary:
            site = Path(temporary)
            (site / "styles.css").write_text("body {}", encoding="utf-8")
            (site / "app.js").write_text("export const a = 1;", encoding="utf-8")
            (site / "index.html").write_text(
                '<link rel="stylesheet" href="./styles.css">\n'
                '<script type="module" src="./app.js"></script>\n',
                encoding="utf-8",
            )
            version = sync_site.stamp_build(site, "v1.0.0")
            html = (site / "index.html").read_text(encoding="utf-8")
            self.assertIn(f'href="./styles.css?v={version}"', html)
            self.assertIn(f'src="./app.js?v={version}"', html)
            self.assertTrue(version.startswith("v1.0.0-"))


if __name__ == "__main__":
    unittest.main()
