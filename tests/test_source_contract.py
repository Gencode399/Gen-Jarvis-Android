import pathlib
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
ANDROID = "http://schemas.android.com/apk/res/android"


class ProjectContractTests(unittest.TestCase):
    def test_all_four_modules_are_included(self):
        settings = (ROOT / "settings.gradle.kts").read_text()
        for module in ("app", "watch", "tv", "tablet", "shared"):
            self.assertIn(f'":{module}"', settings)

    def test_application_ids_and_sdk_matrix(self):
        expected = {
            "app": ("com.genjarvis.app", 26, 35),
            "watch": ("com.genjarvis.watch", 30, 35),
            "tv": ("com.gen.tvos27", 26, 35),
            "tablet": ("com.genjarvis.tablet", 26, 35),
        }
        for module, (app_id, minimum, target) in expected.items():
            gradle = (ROOT / module / "build.gradle.kts").read_text()
            self.assertIn(f'applicationId = "{app_id}"', gradle)
            self.assertIn(f"minSdk = {minimum}", gradle)
            self.assertIn(f"targetSdk = {target}", gradle)

    def test_manifests_are_well_formed_and_entry_points_exist(self):
        manifests = list(ROOT.glob("*/src/main/AndroidManifest.xml"))
        self.assertEqual(len(manifests), 5)
        for path in manifests:
            ET.parse(path)
        tv = ET.parse(ROOT / "tv/src/main/AndroidManifest.xml").getroot()
        categories = {node.attrib.get(f"{{{ANDROID}}}name") for node in tv.findall(".//category")}
        self.assertIn("android.intent.category.HOME", categories)
        self.assertIn("android.intent.category.LEANBACK_LAUNCHER", categories)

    def test_local_protocol_and_pairing_are_present(self):
        source = (ROOT / "shared/src/main/java/com/genjarvis/core/LocalServer.kt").read_text()
        for route in ("/api/pair", "/api/status", "/api/command", "/api/teach", "/api/remote/motion", "/api/remote/click", "/api/unpair", "/ws", "/remote/tv.html"):
            self.assertIn(route, source)
        self.assertIn("val port: Int = 8787", source)
        self.assertIn("isLocalPeer", source)
        self.assertIn("MAX_WS_MESSAGE", source)

    def test_embedded_panel_assets_are_local(self):
        assets = ROOT / "shared/src/main/assets/www"
        for filename in ("index.html", "app.css", "app.js", "tv.html"):
            self.assertTrue((assets / filename).is_file(), filename)
        html = (assets / "index.html").read_text()
        self.assertIn('href="/app.css"', html)
        self.assertIn('src="/app.js"', html)
        js = (assets / "app.js").read_text()
        self.assertIn("/api/status", js)
        self.assertIn("/api/command", js)
        self.assertNotRegex(js, r"https?://")

    def test_site_uses_requested_download_routes_without_fake_apks(self):
        site = (ROOT / "site/index.html").read_text()
        for route in ("/gen-jarvis.apk", "/gen-jarvis-watch.apk", "/gen-tvos27.apk", "/gen-jarvis-tablet.apk"):
            self.assertIn(route, site)
        self.assertFalse((ROOT / "site/gen-jarvis.apk").exists())
        self.assertIn("hey jarvis", site.lower())
        self.assertIn("henüz", site.lower())

    def test_release_is_gated_on_both_emulator_smoke_results(self):
        workflow = (ROOT / ".github/workflows/android-release.yml").read_text()
        self.assertIn("id: phone_smoke", workflow)
        self.assertIn("script: bash -x scripts/smoke-test-emulator.sh", workflow)
        self.assertIn("Enable KVM for Android emulators", workflow)
        self.assertIn("id: wear_smoke", workflow)
        self.assertIn("Require both emulator smoke tests to pass", workflow)
        self.assertIn("if: always()", workflow)
        self.assertIn('outcome="${result#*:}"', workflow)
        self.assertIn('[[ "$outcome" != success ]]', workflow)
        self.assertIn("run: bash -x scripts/run-wear-emulator-smoke.sh", workflow)
        self.assertNotIn("pre-emulator-launch-script:", workflow)
        self.assertIn("Save emulator diagnostics", workflow)
        wear_runner = (ROOT / "scripts/run-wear-emulator-smoke.sh").read_text()
        self.assertIn("TARGET=android-wear-signed", wear_runner)
        self.assertIn("PROFILE=wearos_large_round", wear_runner)
        self.assertIn('adb -s "$SERIAL" shell getprop sys.boot_completed', wear_runner)
        self.assertIn('>> "$LAUNCH_LOG" 2>&1 &', wear_runner)
        self.assertIn("bash scripts/smoke-test-wear.sh", wear_runner)
        wear_smoke = (ROOT / "scripts/smoke-test-wear.sh").read_text()
        self.assertIn("com.genjarvis.watch/.WatchActivity", wear_smoke)
        self.assertIn("pidof com.genjarvis.watch", wear_smoke)

    def test_phone_smoke_checks_panel_markup_without_assuming_flat_html(self):
        smoke = (ROOT / "scripts/smoke-test-emulator.py").read_text()
        self.assertIn('b"GEN " in html and b"JARVIS" in html', smoke)
        self.assertIn('"/api/local/pairing"', smoke)
        self.assertIn('"/api/pair"', smoke)
        self.assertIn('"/api/remote/motion"', smoke)
        self.assertIn("websocket_smoke(token)", smoke)

    def test_rust_ffi_and_jni_sources_exist(self):
        rust = ROOT / "native/gentv-core/src/lib.rs"
        cpp = ROOT / "tv/src/main/cpp/native_core.cpp"
        self.assertTrue(rust.is_file())
        self.assertTrue(cpp.is_file())
        self.assertIn("#[cfg(test)]", rust.read_text())
        self.assertIn("Java_com_gen_tvos27_NativeCore_nativeSearchScore", cpp.read_text())


if __name__ == "__main__":
    unittest.main()
