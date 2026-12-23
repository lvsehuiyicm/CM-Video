import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest


spec = importlib.util.spec_from_file_location("plugin_inputs", Path(__file__).with_name("plugin-inputs.py"))
plugin_inputs = importlib.util.module_from_spec(spec)
spec.loader.exec_module(plugin_inputs)


class PluginInputsTests(unittest.TestCase):
    EXO = "player/src/media3/java/xyz/doikki/videoplayer/exo/Engine.java"
    IJK = "player/src/main/java/tv/danmaku/ijk/media/player/Engine.java"
    SHARED = "core/src/main/java/example/Shared.java"
    CONST = "core/src/main/java/example/Constants.java"

    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.addCleanup(self.temporary.cleanup)
        self.root = Path(self.temporary.name)
        self.git("init", "-q")
        self.git("config", "user.name", "Release Test")
        self.git("config", "user.email", "test@example.invalid")
        self.git("config", "core.autocrlf", "false")
        self.write(self.EXO, "package xyz.doikki.videoplayer.exo; import example.Shared; public class Engine { int value = Shared.VALUE; }\n")
        self.write(self.IJK, "package tv.danmaku.ijk.media.player; public class Engine { int value = 1; }\n")
        self.write(self.SHARED, "package example; public class Shared { public static final int VALUE = Constants.VALUE; }\n")
        self.write(self.CONST, "package example; public class Constants { public static final int VALUE = 1; }\n")
        self.write("player/build.gradle", "dependencies { api 'example:player:1.0' }\n")
        self.write("core/build.gradle", "dependencies { api project(':player') }\n")
        self.write("build.gradle", "classpath 'com.android.tools.build:gradle:9.3.0'\n")
        for abi in plugin_inputs.ABIS:
            self.write(f"player/src/main/jniLibs/{abi}/libijkffmpeg.so", b"ijk native " + abi.encode())
            self.write(f"third_party/media3/libraries/decoder_ffmpeg/src/main/jniLibs/{abi}/libavcodec.so", b"ffmpeg " + abi.encode())
        self.commit()

    def git(self, *args):
        return subprocess.run(["git", "-C", str(self.root), *args], check=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE).stdout

    def write(self, path, content):
        file = self.root / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_bytes(content.encode() if isinstance(content, str) else content)

    def commit(self):
        self.git("add", "--all")
        self.git("commit", "-qm", "fixture")

    def fingerprints(self, ref=None):
        return plugin_inputs.fingerprint_plugins(self.root, ref)

    def changed(self, before):
        return {key for key, value in self.fingerprints().items() if value != before[key]}

    def test_git_ref_matches_working_tree_without_checkout(self):
        before = self.git("status", "--porcelain")
        self.assertEqual(self.fingerprints("HEAD"), self.fingerprints())
        self.assertEqual(self.git("status", "--porcelain"), before)

    def test_ui_extension_versions_and_release_metadata_are_unrelated(self):
        before = self.fingerprints()
        for path in (
            "app-mobile/src/main/java/com/github/tvbox/osc/mobile/ui/Screen.kt",
            "app-mobile/src/main/java/com/github/tvbox/osc/mobile/ext/zhuiju/Plugin.kt",
            "app-mobile/build.gradle", "app-mobile/src/main/AndroidManifest.xml",
            "tools/plugin-api/versions.json", "tools/mobile-protection.gradle",
            ".github/workflows/release.yml", "README.md",
            "player/src/test/java/xyz/doikki/videoplayer/exo/EngineTest.java",
            "player/src/debug/java/xyz/doikki/videoplayer/exo/DebugEngine.java",
        ):
            self.write(path, "unrelated change\n")
        self.assertEqual(self.fingerprints(), before)

    def test_own_source_changes_only_its_player(self):
        before = self.fingerprints()
        self.write(self.IJK, "package tv.danmaku.ijk.media.player; public class Engine { int value = 2; }\n")
        self.assertEqual(self.changed(before), {f"ijk/{abi}" for abi in plugin_inputs.ABIS})

    def test_new_untracked_playback_source_is_an_input(self):
        before = self.fingerprints()
        self.write("player/src/media3/java/xyz/doikki/videoplayer/exo/NewEngine.java", "package xyz.doikki.videoplayer.exo; class NewEngine {}\n")
        self.assertEqual(self.changed(before), {f"media3/{abi}" for abi in plugin_inputs.ABIS})

    def test_kotlin_declarations_do_not_need_to_match_the_file_name(self):
        before = self.fingerprints()
        self.write("core/src/main/kotlin/com/github/tvbox/osc/player/Factories.kt",
                   "package com.github.tvbox.osc.player\nclass ExoFactory\n")
        self.assertEqual(self.changed(before), {f"media3/{abi}" for abi in plugin_inputs.ABIS})

    def test_deleted_source_is_an_input_change(self):
        path = "player/src/media3/java/xyz/doikki/videoplayer/exo/Extra.java"
        self.write(path, "package xyz.doikki.videoplayer.exo; class Extra {}\n")
        self.commit()
        before = self.fingerprints()
        (self.root / path).unlink()
        self.assertEqual(self.changed(before), {f"media3/{abi}" for abi in plugin_inputs.ABIS})

    def test_transitive_same_package_shared_constant_is_an_input(self):
        before = self.fingerprints()
        self.write(self.CONST, "package example; public class Constants { public static final int VALUE = 2; }\n")
        self.assertEqual(self.changed(before), {f"media3/{abi}" for abi in plugin_inputs.ABIS})

    def test_static_import_and_fully_qualified_dependencies(self):
        self.write(self.IJK, "package tv.danmaku.ijk.media.player; import static example.Shared.VALUE; class Engine { int a = VALUE; example.Constants b; }\n")
        before = self.fingerprints()
        self.write(self.CONST, "package example; class Constants { public static final int VALUE = 2; }\n")
        self.assertEqual(self.changed(before), set(before))

    def test_wildcard_imports_include_source_dependencies(self):
        self.write(self.IJK, "package tv.danmaku.ijk.media.player; import example.*; class Engine { Shared value; }\n")
        inputs = plugin_inputs.collect_inputs(self.root)
        self.assertIn(self.CONST, inputs["ijk/arm64-v8a"])

    def test_native_binaries_change_only_their_abi_and_owner(self):
        before = self.fingerprints()
        self.write("player/src/main/jniLibs/arm64-v8a/libijkffmpeg.so", b"new native payload")
        self.assertEqual(self.changed(before), {"ijk/arm64-v8a"})
        before = self.fingerprints()
        self.write("third_party/media3/libraries/decoder_ffmpeg/src/main/jniLibs/armeabi-v7a/libavcodec.so", b"new ffmpeg payload")
        self.assertEqual(self.changed(before), {"media3/armeabi-v7a"})

    def test_unrelated_native_library_is_excluded(self):
        before = self.fingerprints()
        self.write("player/src/main/jniLibs/arm64-v8a/libp2p.so", b"p2p change")
        self.write("app-mobile/src/main/jniLibs/arm64-v8a/libmobile_guard.so", b"guard build drift")
        self.assertEqual(self.fingerprints(), before)

    def test_declared_dependency_and_local_library_are_inputs(self):
        before = self.fingerprints()
        self.write("player/build.gradle", "dependencies { api 'example:player:2.0' }\n")
        self.assertEqual(self.changed(before), set(before))
        before = self.fingerprints()
        self.write("player/libs/player.aar", b"aar binary")
        self.assertEqual(self.changed(before), set(before))

    def test_crlf_and_lf_source_checkouts_match(self):
        before = self.fingerprints("HEAD")
        path = self.root / self.EXO
        path.write_bytes(path.read_bytes().replace(b"\n", b"\r\n"))
        self.assertEqual(self.fingerprints(), before)

    def test_historical_source_is_independent_of_current_changes(self):
        before = self.fingerprints("HEAD")
        self.write(self.IJK, "package tv.danmaku.ijk.media.player; class Engine { int changed = 100; }\n")
        self.assertEqual(self.fingerprints("HEAD"), before)
        self.assertNotEqual(self.fingerprints(), before)

    def test_media3_renderer_headers_and_provenance_are_architecture_specific(self):
        module = "third_party/media3/libraries/decoder_ffmpeg"
        self.write(module + "/src/main/java/androidx/media3/decoder/ffmpeg/Decoder.java", "package androidx.media3.decoder.ffmpeg; class Decoder {}\n")
        for abi in plugin_inputs.ABIS:
            self.write(module + f"/src/main/renderer-sdk/{abi}/include/renderer.h", "#define VALUE 1\n")
        provenance = module + "/src/main/resources/META-INF/androidx.media3.decoder.ffmpeg/native-dependencies.properties"
        self.write(provenance, "sha256.arm64-v8a.libavcodec.so=a\nsha256.armeabi-v7a.libavcodec.so=b\n")
        before = self.fingerprints()
        self.write(module + "/src/main/renderer-sdk/arm64-v8a/include/renderer.h", "#define VALUE 2\n")
        self.write(provenance, "sha256.arm64-v8a.libavcodec.so=updated\nsha256.armeabi-v7a.libavcodec.so=b\n")
        self.assertEqual(self.changed(before), {"media3/arm64-v8a"})

    def test_missing_player_sources_fail_instead_of_claiming_equal_inputs(self):
        (self.root / self.IJK).unlink()
        with self.assertRaisesRegex(ValueError, "No ijk sources"):
            self.fingerprints()

    def test_cli_emits_scheme_and_four_fingerprints(self):
        output = subprocess.run([sys.executable, str(Path(__file__).with_name("plugin-inputs.py")), "--root", str(self.root), "--ref", "HEAD"],
                                check=True, stdout=subprocess.PIPE).stdout
        report = json.loads(output)
        self.assertEqual(report["scheme"], plugin_inputs.INPUT_SCHEME)
        self.assertEqual({key: value["fingerprint"] for key, value in report["plugins"].items()}, self.fingerprints("HEAD"))


if __name__ == "__main__":
    unittest.main()
