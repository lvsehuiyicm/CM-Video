import base64
import hashlib
import http.client
import importlib.util
import io
import json
import tempfile
import unittest
import urllib.error
import urllib.request
import zipfile
from pathlib import Path
from unittest.mock import Mock, patch


spec = importlib.util.spec_from_file_location("release_baseline", Path(__file__).with_name("restore-release-baseline.py"))
baseline = importlib.util.module_from_spec(spec)
spec.loader.exec_module(baseline)


def asset(name, data=b"asset", identity=1):
    return {"id": identity, "name": name, "size": len(data), "digest": "sha256:" + hashlib.sha256(data).hexdigest()}


def release(tag, assets=(), day=1, draft=False):
    return {"tag_name": tag, "assets": list(assets), "draft": draft,
            "published_at": f"2026-11-{day:02d}T12:00:00Z", "target_commitish": "main"}


def state():
    return {
        "versions": {
            "hostApi": 1, "hostVersion": "1.0.9",
            "plugins": {"ijk": {"api": 1, "versions": {abi: "1.0.2" for abi in baseline.ABIS}}},
        },
        "baseline": {
            "hostVersion": "1.0.9", "hostFingerprint": "a" * 64,
            "fingerprintScheme": "content-v1",
            "plugins": {f"ijk/{abi}": {"version": "1.0.2", "fingerprint": "b" * 64} for abi in baseline.ABIS},
        },
    }


def package_bytes(package, include_digest=True):
    output = io.BytesIO()
    manifest = {"pluginId": package["identity"], "pluginVersion": package["version"], "abis": [package["abi"]]}
    if include_digest:
        manifest["contentSha256"] = "e" * 64
    with zipfile.ZipFile(output, "w") as archive:
        archive.writestr("plugin.json", json.dumps(manifest))
        archive.writestr("plugin.sig", b"signature verified later by the release verifier")
        archive.writestr("payload.kpg", b"encrypted payload")
    return output.getvalue()


class BaselineSelectionTests(unittest.TestCase):
    def test_newer_toolchain_and_drafts_do_not_reset_product_baseline(self):
        expected = release("v1.6.0-build.6", [asset(baseline.STATE_ASSET)], day=20)
        releases = [release("toolchain-llvm14-pluto", [asset("koreplay-ollvm-abc.tar.gz")], day=26),
                    release("v1.6.0-build.7", [asset(baseline.STATE_ASSET)], day=25, draft=True), expected]
        self.assertIs(baseline.select_baseline(releases), expected)

    def test_custom_toolchain_tag_with_toolchain_asset_is_not_a_product(self):
        self.assertIsNone(baseline.select_baseline([
            release("llvm-tooling", [asset("koreplay-ollvm-abc.tar.gz")])]))

    def test_newer_stateless_release_is_skipped_for_latest_valid_state(self):
        expected = release("v1.6.0-build.5", [asset(baseline.STATE_ASSET)], day=20)
        releases = [expected, release("v1.6.0-build.6", [asset("ijk-arm64-v8a-v1.0.2.koreplugin")], day=21)]
        self.assertIs(baseline.select_baseline(releases), expected)

    def test_product_history_without_state_fails_closed(self):
        with self.assertRaisesRegex(ValueError, "refusing to reset"):
            baseline.select_baseline([release("v1.6.0-build.1")])

    def test_arbitrary_tag_with_apk_counts_as_product_history(self):
        with self.assertRaisesRegex(ValueError, "refusing to reset"):
            baseline.select_baseline([release("android-preview", [asset("app.apk")])])

    def test_actual_first_release_is_the_only_empty_baseline(self):
        self.assertIsNone(baseline.select_baseline([]))
        self.assertIsNone(baseline.select_baseline([release("v1.6.0-build.1", draft=True)]))

    def test_publication_time_is_used_instead_of_api_order(self):
        old = release("v1.6.0-build.1", [asset(baseline.STATE_ASSET)], day=1)
        new = release("v1.6.0-build.2", [asset(baseline.STATE_ASSET)], day=2)
        self.assertIs(baseline.select_baseline([old, new]), new)

    def test_unsafe_asset_name_and_duplicate_assets_are_rejected(self):
        with self.assertRaises(ValueError):
            baseline.validate_release(release("v1.6.0", [asset("../escape")]))
        with self.assertRaises(ValueError):
            baseline.validate_release(release("v1.6.0", [asset("same"), asset("same", identity=2)]))


class PublishedInventoryTests(unittest.TestCase):
    def test_exact_versions_are_found_across_incremental_release_history(self):
        packages = baseline.required_packages(state())
        first, second = list(packages.values())
        arm64 = asset(first["name"], identity=10)
        arm32 = asset(second["name"], identity=11)
        releases = [release("v1.6.0-build.6", [asset(baseline.STATE_ASSET)], day=26),
                    release("v1.6.0-build.5", [arm64], day=25), release("v1.6.0-build.2", [arm32], day=22)]
        found = baseline.find_packages(releases, packages)
        self.assertEqual({item["id"] for item in found.values()}, {10, 11})
        self.assertEqual({item["version"] for item in packages.values()}, {"1.0.2"})

    def test_missing_exact_version_is_not_replaced_by_a_newer_package(self):
        packages = baseline.required_packages(state())
        releases = [release("v1.6.0", [asset("ijk-arm64-v8a-v1.0.3.koreplugin")])]
        with self.assertRaisesRegex(ValueError, "Missing published baseline packages"):
            baseline.find_packages(releases, packages)

    def test_draft_asset_does_not_satisfy_published_inventory(self):
        packages = baseline.required_packages(state())
        draft = release("v1.6.0", [asset(item["name"], identity=index + 1)
                                   for index, item in enumerate(packages.values())], draft=True)
        with self.assertRaisesRegex(ValueError, "Missing published"):
            baseline.find_packages([draft], packages)

    def test_conflicting_bytes_for_same_version_fail_closed(self):
        packages = baseline.required_packages(state())
        older = release("v1.6.0-build.1", [asset(item["name"], b"old", index + 1)
                                           for index, item in enumerate(packages.values())])
        newer = release("v1.6.0-build.2", [asset(next(iter(packages.values()))["name"], b"new", 8)], day=2)
        with self.assertRaisesRegex(ValueError, "conflicting assets"):
            baseline.find_packages([newer, older], packages)

    def test_duplicate_legacy_assets_without_digest_do_not_block(self):
        packages = baseline.required_packages(state())
        originals = [asset(item["name"], b"same", index + 1) for index, item in enumerate(packages.values())]
        copies = [{**item, "id": item["id"] + 10, "digest": None} for item in originals]
        found = baseline.find_packages([release("v1.6.0-build.2", copies, day=2),
                                        release("v1.6.0-build.1", originals)], packages)
        self.assertEqual({item["id"] for item in found.values()}, {1, 2})
        for item in originals:
            item.pop("digest")
        found = baseline.find_packages([release("v1.6.0-build.2", copies, day=2),
                                        release("v1.6.0-build.1", originals)], packages)
        self.assertEqual({item["id"] for item in found.values()}, {11, 12})

    def test_missing_state_inventory_and_version_disagreement_fail(self):
        invalid = state()
        del invalid["baseline"]["plugins"]["ijk/arm64-v8a"]
        with self.assertRaisesRegex(ValueError, "version disagrees"):
            baseline.required_packages(invalid)
        invalid = state()
        invalid["baseline"]["plugins"]["ijk/arm64-v8a"]["version"] = "1.0.3"
        with self.assertRaisesRegex(ValueError, "version disagrees"):
            baseline.required_packages(invalid)

    def test_extensions_are_included_with_their_existing_versions(self):
        value = state()
        value["versions"]["extensionApi"] = 1
        value["versions"]["extensions"] = {"demo": {"versions": {abi: "1.2.3" for abi in baseline.ABIS}}}
        value["baseline"]["plugins"].update({f"demo/{abi}": {"version": "1.2.3", "fingerprint": "d" * 64}
                                               for abi in baseline.ABIS})
        packages = baseline.required_packages(value)
        self.assertEqual(packages["demo/armeabi-v7a"]["name"], "demo-armeabi-v7a-v1.2.3.koreplugin")

    def test_invalid_recorded_source_commit_is_rejected(self):
        value = state()
        value["baseline"]["sourceCommit"] = "main"
        with self.assertRaisesRegex(ValueError, "source commit"):
            baseline.required_packages(value)

    def test_removed_extension_version_reservation_is_not_an_active_package(self):
        value = state()
        value["versions"]["extensions"] = {"removed": {"versions": {abi: "1.0.1" for abi in baseline.ABIS}}}
        self.assertEqual(set(baseline.required_packages(value)), {f"ijk/{abi}" for abi in baseline.ABIS})

    def test_legacy_redundant_fields_are_restored_without_new_versions(self):
        value = state()
        del value["baseline"]["hostVersion"]
        del value["baseline"]["plugins"]["ijk/arm64-v8a"]["version"]
        value["baseline"]["sourceCommit"] = None
        normalized = baseline.normalize_state(value)
        self.assertEqual(normalized["versions"], value["versions"])
        self.assertEqual(normalized["baseline"]["hostVersion"], "1.0.9")
        self.assertNotIn("sourceCommit", normalized["baseline"])
        self.assertEqual(normalized["baseline"]["plugins"]["ijk/arm64-v8a"]["version"], "1.0.2")
        self.assertEqual(len(baseline.required_packages(normalized)), 2)

    def test_bare_legacy_state_uses_published_versions_with_historical_api_seed(self):
        value = state()
        seed = json.loads(json.dumps(value["versions"]))
        seed["hostVersion"] = "1.0.0"
        seed["plugins"]["ijk"]["versions"] = {abi: "1.0.0" for abi in baseline.ABIS}
        normalized = baseline.normalize_state(value["baseline"], seed)
        self.assertEqual(normalized["versions"], value["versions"])
        self.assertEqual(len(baseline.required_packages(normalized)), 2)

    def test_zip_with_different_component_or_version_is_rejected(self):
        expected = next(iter(baseline.required_packages(state()).values()))
        wrong = {**expected, "version": "1.0.3"}
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / expected["name"]
            path.write_bytes(package_bytes(wrong))
            with self.assertRaisesRegex(ValueError, "identity or version mismatch"):
                baseline.validate_package(path, expected)
            path.write_bytes(b"not a zip")
            with self.assertRaisesRegex(ValueError, "Invalid published plugin"):
                baseline.validate_package(path, expected)


class GitHubApiTests(unittest.TestCase):
    def setUp(self):
        self.client = baseline.GitHub("owner/repo", "test-token", sleep=lambda delay: None)

    def test_release_list_is_paginated(self):
        page = [release(f"v1.0.0-build.{index}") for index in range(100)]
        tail = release("v1.0.0-build.100", day=2)
        with patch.object(self.client, "get", side_effect=[page, [tail]]) as get:
            self.assertEqual(len(self.client.releases()), 101)
        self.assertEqual(get.call_args_list[1].args[0], "/repos/owner/repo/releases?per_page=100&page=2")

    def test_lightweight_tag_resolves_commit_instead_of_target_commitish(self):
        with patch.object(self.client, "get", return_value={"object": {"type": "commit", "sha": "a" * 40}}) as get:
            self.assertEqual(self.client.tag_commit("v1.6.0-build.6"), "a" * 40)
        get.assert_called_once_with("/repos/owner/repo/git/ref/tags/v1.6.0-build.6")

    def test_nested_annotated_tag_resolves_commit(self):
        objects = [{"object": {"type": "tag", "sha": "a" * 40}},
                   {"object": {"type": "tag", "sha": "b" * 40}},
                   {"object": {"type": "commit", "sha": "c" * 40}}]
        with patch.object(self.client, "get", side_effect=objects) as get:
            self.assertEqual(self.client.tag_commit("release/test"), "c" * 40)
        self.assertEqual(get.call_args_list[0].args[0], "/repos/owner/repo/git/ref/tags/release%2Ftest")
        self.assertEqual(get.call_args_list[2].args[0], "/repos/owner/repo/git/tags/" + "b" * 40)

    def test_historical_version_seed_is_read_at_exact_commit(self):
        versions = state()["versions"]
        response = {"encoding": "base64", "content": base64.b64encode(json.dumps(versions).encode()).decode()}
        with patch.object(self.client, "get", return_value=response) as get:
            self.assertEqual(self.client.version_seed("c" * 40), versions)
        get.assert_called_once_with("/repos/owner/repo/contents/tools/plugin-api/versions.json?ref=" + "c" * 40)

    def test_tag_cycle_and_noncommit_target_fail(self):
        with patch.object(self.client, "get", return_value={"object": {"type": "tag", "sha": "a" * 40}}):
            with self.assertRaisesRegex(ValueError, "cycle"):
                self.client.tag_commit("v1.0.0")
        with patch.object(self.client, "get", return_value={"object": {"type": "tree", "sha": "a" * 40}}):
            with self.assertRaisesRegex(ValueError, "does not point to a commit"):
                self.client.tag_commit("v1.0.0")

    def test_digest_and_size_are_checked_when_downloading(self):
        good = asset("package.koreplugin", b"correct")
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / good["name"]
            with patch.object(self.client, "open", return_value=io.BytesIO(b"correct")):
                self.client.download(good, path)
            self.assertEqual(path.read_bytes(), b"correct")
            with patch.object(self.client, "open", return_value=io.BytesIO(b"altered")):
                with self.assertRaisesRegex(ValueError, "SHA-256 mismatch"):
                    self.client.download(good, path)
            self.assertFalse(path.exists())

    def test_legacy_asset_without_digest_still_requires_matching_size(self):
        legacy = asset("old.koreplugin", b"correct")
        legacy.pop("digest")
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / legacy["name"]
            with patch.object(self.client, "open", return_value=io.BytesIO(b"correct")):
                self.client.download(legacy, path)
            self.assertTrue(path.exists())
            with patch.object(self.client, "open", side_effect=[io.BytesIO(b"short") for _ in range(3)]):
                with self.assertRaisesRegex(ValueError, "network failed after 3 attempts"):
                    self.client.download(legacy, path)

    def test_bad_digest_algorithm_is_not_silently_ignored(self):
        malformed = asset("package.koreplugin")
        malformed["digest"] = "md5:abc"
        with self.assertRaisesRegex(ValueError, "Invalid GitHub asset digest"):
            baseline.asset_digest(malformed)

    def test_network_errors_do_not_expose_token_or_fall_back(self):
        opener = Mock()
        opener.open.side_effect = urllib.error.URLError("test-token signed-location")
        client = baseline.GitHub("owner/repo", "test-token", opener=opener, sleep=lambda delay: None)
        with self.assertRaises(ValueError) as raised:
            client.releases()
        self.assertNotIn("test-token", str(raised.exception))
        self.assertNotIn("signed-location", str(raised.exception))
        self.assertEqual(opener.open.call_count, 3)

    def test_transient_service_error_then_success_is_retried(self):
        error = urllib.error.HTTPError("https://api.github.com/test", 503, "unavailable", {}, None)
        with patch.object(self.client, "open", side_effect=[error, io.BytesIO(b"[]")]) as opening:
            self.assertEqual(self.client.releases(), [])
        self.assertEqual(opening.call_count, 2)

    def test_authentication_failure_is_not_retried(self):
        error = urllib.error.HTTPError("https://api.github.com/test", 401, "unauthorized", {}, None)
        with patch.object(self.client, "open", side_effect=error) as opening:
            with self.assertRaisesRegex(ValueError, "HTTP 401"):
                self.client.releases()
        self.assertEqual(opening.call_count, 1)

    def test_rate_limit_retry_after_is_bounded(self):
        error = urllib.error.HTTPError("https://api.github.com/test", 429, "limited", {"Retry-After": "120"}, None)
        with patch.object(self.client, "open", side_effect=[error, io.BytesIO(b"[]")]), patch.object(self.client, "sleep") as sleep:
            self.assertEqual(self.client.releases(), [])
        sleep.assert_called_once_with(30)

    def test_truncated_asset_download_restarts_and_succeeds(self):
        metadata = asset("package.koreplugin", b"complete")
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / metadata["name"]
            with patch.object(self.client, "open", side_effect=[io.BytesIO(b"short"), io.BytesIO(b"complete")]) as opening:
                self.client.download(metadata, path)
            self.assertEqual(path.read_bytes(), b"complete")
            self.assertEqual(opening.call_count, 2)

    def test_response_stream_disconnect_is_retried(self):
        broken = Mock()
        broken.__enter__ = Mock(return_value=broken)
        broken.__exit__ = Mock(return_value=False)
        broken.read.side_effect = http.client.IncompleteRead(b"", 100)
        with patch.object(self.client, "open", side_effect=[broken, io.BytesIO(b"[]")]):
            self.assertEqual(self.client.releases(), [])

    def test_asset_redirect_does_not_forward_authorization(self):
        request = urllib.request.Request("https://api.github.com/repos/owner/repo/releases/assets/1",
                                         headers={"Authorization": "Bearer secret"})
        redirected = baseline.NoCredentialRedirect().redirect_request(
            request, None, 302, "Found", {}, "https://release-assets.githubusercontent.com/signed-download")
        self.assertIsNone(redirected.get_header("Authorization"))

    def test_asset_redirect_cannot_downgrade_to_http(self):
        request = urllib.request.Request("https://api.github.com/repos/owner/repo/releases/assets/1",
                                         headers={"Authorization": "Bearer secret"})
        with self.assertRaisesRegex(ValueError, "must use HTTPS"):
            baseline.NoCredentialRedirect().redirect_request(
                request, None, 302, "Found", {}, "http://api.github.com/download")


class RestoreIntegrationTests(unittest.TestCase):
    def fixture(self, value=None):
        value = value or state()
        packages = baseline.required_packages(value)
        contents = {1: json.dumps(value).encode()}
        assets = [asset(baseline.STATE_ASSET, contents[1], 1)]
        for index, package in enumerate(packages.values(), start=2):
            contents[index] = package_bytes(package)
            assets.append(asset(package["name"], contents[index], index))
        client = Mock()
        client.releases.return_value = [release("v1.6.0-build.6", [assets[0]], day=26),
                                        release("v1.6.0-build.3", assets[1:], day=23)]
        client.tag_commit.return_value = "c" * 40
        client.download.side_effect = lambda metadata, path: path.write_bytes(contents[metadata["id"]])
        return client, value, packages

    def test_restore_bootstraps_source_commit_and_preserves_versions_and_packages(self):
        client, value, packages = self.fixture()
        restored = []

        def capture(root, dist, command, state_file=None):
            self.assertEqual(command, "restore-state")
            restored.append(json.loads(state_file.read_text(encoding="utf-8")))

        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release", side_effect=capture):
            root = Path(temporary)
            result = baseline.restore(client, root, root / "dist", root / "published")
            self.assertEqual(result["baseline_tag"], "v1.6.0-build.6")
            self.assertEqual(result["baseline_commit"], "c" * 40)
            self.assertEqual(result["baseline_source_commit"], "c" * 40)
            self.assertEqual(result["requires_content_digests"], "false")
            self.assertEqual({path.name for path in (root / "published").iterdir()},
                             {package["name"] for package in packages.values()})
        self.assertEqual(restored[0]["versions"], value["versions"])
        self.assertEqual(restored[0]["baseline"]["sourceCommit"], "c" * 40)
        self.assertNotIn("sourceCommit", value["baseline"])

    def test_existing_source_commit_is_preserved(self):
        value = state()
        value["baseline"]["sourceCommit"] = "d" * 40
        client, _, _ = self.fixture(value)
        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release"):
            root = Path(temporary)
            result = baseline.restore(client, root, root / "dist", root / "published")
        self.assertEqual(result["baseline_source_commit"], "d" * 40)
        self.assertEqual(result["baseline_commit"], "c" * 40)

    def test_bare_historical_state_restores_original_component_versions(self):
        client, value, packages = self.fixture()
        contents = {1: json.dumps(value["baseline"]).encode()}
        for index, package in enumerate(packages.values(), start=2):
            contents[index] = package_bytes(package)
        client.download.side_effect = lambda metadata, path: path.write_bytes(contents[metadata["id"]])
        client.version_seed.return_value = value["versions"]
        restored = []

        def capture(root, dist, command, state_file=None):
            restored.append(json.loads(state_file.read_text(encoding="utf-8")))

        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release", side_effect=capture):
            root = Path(temporary)
            baseline.restore(client, root, root / "dist", root / "published")
        client.version_seed.assert_called_once_with("c" * 40)
        self.assertEqual(restored[0]["versions"], value["versions"])

    def test_first_run_initializes_only_when_no_product_history_exists(self):
        client = Mock()
        client.releases.return_value = [release("toolchain-llvm14-pluto", [asset("koreplay-ollvm-a.tar.gz")])]
        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release") as invoke:
            root = Path(temporary)
            result = baseline.restore(client, root, root / "dist", root / "published")
            invoke.assert_called_once_with(root.resolve(), (root / "dist").resolve(), "initialize-state")
        self.assertEqual(result["initialized"], "true")
        self.assertEqual(result["requires_content_digests"], "false")
        client.download.assert_not_called()

    def test_missing_digest_in_old_package_requests_report_even_after_state_migration(self):
        client, value, packages = self.fixture()
        contents = {1: json.dumps(value).encode()}
        for index, package in enumerate(packages.values(), start=2):
            contents[index] = package_bytes(package, include_digest=index != 2)
        client.download.side_effect = lambda metadata, path: path.write_bytes(contents[metadata["id"]])
        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release"):
            root = Path(temporary)
            result = baseline.restore(client, root, root / "dist", root / "published")
        self.assertEqual(result["requires_content_digests"], "true")

    def test_legacy_fingerprint_scheme_requests_content_report(self):
        value = state()
        del value["baseline"]["fingerprintScheme"]
        client, _, _ = self.fixture(value)
        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release"):
            root = Path(temporary)
            result = baseline.restore(client, root, root / "dist", root / "published")
        self.assertEqual(result["requires_content_digests"], "true")

    def test_missing_package_does_not_restore_state_or_initialize(self):
        client, _, _ = self.fixture()
        client.releases.return_value[1]["assets"].pop()
        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release") as invoke:
            root = Path(temporary)
            with self.assertRaisesRegex(ValueError, "Missing published"):
                baseline.restore(client, root, root / "dist", root / "published")
            invoke.assert_not_called()
            self.assertEqual(list((root / "published").iterdir()), [])

    def test_bad_state_does_not_fall_back_to_older_baseline(self):
        client, _, _ = self.fixture()
        client.download.side_effect = lambda metadata, path: path.write_bytes(b"not json")
        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release") as invoke:
            root = Path(temporary)
            with self.assertRaisesRegex(ValueError, "invalid JSON"):
                baseline.restore(client, root, root / "dist", root / "published")
            invoke.assert_not_called()

    def test_stale_package_directory_is_rejected(self):
        client, _, _ = self.fixture()
        with tempfile.TemporaryDirectory() as temporary, patch.object(baseline, "run_mobile_release") as invoke:
            root = Path(temporary)
            published = root / "published"
            published.mkdir()
            (published / "ijk-arm64-v8a-v0.0.1.koreplugin").write_bytes(b"stale")
            with self.assertRaisesRegex(ValueError, "stale packages"):
                baseline.restore(client, root, root / "dist", published)
            invoke.assert_not_called()


if __name__ == "__main__":
    unittest.main()
