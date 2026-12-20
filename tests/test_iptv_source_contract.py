import pathlib
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parents[1]
ANDROID = "http://schemas.android.com/apk/res/android"


class IptvSourceContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.activity = (ROOT / "tv/src/main/java/com/gen/tvos27/IptvActivity.kt").read_text()
        cls.repository = (ROOT / "tv/src/main/java/com/gen/tvos27/IptvRepository.kt").read_text()
        cls.recorder = (ROOT / "tv/src/main/java/com/gen/tvos27/IptvRecorder.kt").read_text()
        cls.tv_input_service = (ROOT / "tv/src/main/java/com/gen/tvos27/IptvTvInputService.kt").read_text()
        cls.tv_input_bridge = (ROOT / "tv/src/main/java/com/gen/tvos27/IptvTvInputBridge.kt").read_text()

    def test_tv_manifest_grants_network_and_keeps_iptv_activity_internal(self):
        manifest = ET.parse(ROOT / "tv/src/main/AndroidManifest.xml").getroot()
        permissions = {
            node.attrib.get(f"{{{ANDROID}}}name")
            for node in manifest.findall("uses-permission")
        }
        self.assertIn("android.permission.INTERNET", permissions)
        activity = next(
            node for node in manifest.findall(".//activity")
            if node.attrib.get(f"{{{ANDROID}}}name") == ".IptvActivity"
        )
        self.assertEqual(activity.attrib.get(f"{{{ANDROID}}}exported"), "false")
        self.assertEqual(activity.attrib.get(f"{{{ANDROID}}}screenOrientation"), "landscape")

    def test_tv_input_service_is_registered_for_compatible_live_tv_hosts(self):
        manifest = ET.parse(ROOT / "tv/src/main/AndroidManifest.xml").getroot()
        service = next(
            node for node in manifest.findall(".//service")
            if node.attrib.get(f"{{{ANDROID}}}name") == ".IptvTvInputService"
        )
        self.assertEqual(service.attrib.get(f"{{{ANDROID}}}exported"), "true")
        self.assertEqual(
            service.attrib.get(f"{{{ANDROID}}}permission"),
            "android.permission.BIND_TV_INPUT",
        )
        actions = {node.attrib.get(f"{{{ANDROID}}}name") for node in service.findall(".//action")}
        self.assertIn("android.media.tv.TvInputService", actions)
        metadata = next(
            node for node in service.findall("meta-data")
            if node.attrib.get(f"{{{ANDROID}}}name") == "android.media.tv.input"
        )
        self.assertEqual(metadata.attrib.get(f"{{{ANDROID}}}resource"), "@xml/gen_iptv_tv_input")
        ET.parse(ROOT / "tv/src/main/res/xml/gen_iptv_tv_input.xml")
        self.assertIn("android.software.live_tv", {
            node.attrib.get(f"{{{ANDROID}}}name")
            for node in manifest.findall("uses-feature")
        })

    def test_tv_provider_bridge_does_not_publish_stream_urls(self):
        self.assertIn("repository.saveTvInputCatalog", self.tv_input_bridge)
        self.assertIn("COLUMN_INTERNAL_PROVIDER_ID, channel.id", self.tv_input_bridge)
        self.assertNotIn("COLUMN_INTERNAL_PROVIDER_DATA, channel.url", self.tv_input_bridge)
        self.assertIn("tvInputCatalog()", self.tv_input_service)
        self.assertIn("player.setDataSource", self.tv_input_service)
        self.assertIn("Cipher.getInstance(\"AES/GCM/NoPadding\")", self.repository)
        self.assertIn("AtomicFile(File(appContext.filesDir, TV_INPUT_CATALOG_FILE))", self.repository)
        self.assertIn("confirmSystemTvSync()", self.activity)

    def test_launcher_has_a_direct_gen_iptv_entry(self):
        launcher = (ROOT / "tv/src/main/java/com/gen/tvos27/TvHomeActivity.kt").read_text()
        self.assertIn('card("GEN IPTV"', launcher)
        self.assertIn("Intent(this, IptvActivity::class.java)", launcher)

    def test_m3u_attribute_pattern_handles_quoted_and_unquoted_values(self):
        match = re.search(r'val attributePattern = Regex\("""(.*?)"""\)', self.repository)
        self.assertIsNotNone(match)
        pattern = re.compile(match.group(1))
        metadata = (
            '#EXTINF:-1 tvg-id="news.1" tvg-name=\'Daily News\' '
            'group-title=News tvg-logo="https://img.example/logo.png",Evening News'
        )
        attributes = {}
        for found in pattern.finditer(metadata):
            value = next((part for part in found.groups()[1:] if part), "")
            attributes[found.group(1).lower()] = value
        self.assertEqual(attributes["tvg-id"], "news.1")
        self.assertEqual(attributes["tvg-name"], "Daily News")
        self.assertEqual(attributes["group-title"], "News")
        self.assertEqual(attributes["tvg-logo"], "https://img.example/logo.png")
        self.assertIn(r'removePrefix("\uFEFF")', self.repository)

    def test_playlist_vault_and_network_fetch_have_explicit_bounds(self):
        for required in (
            'Cipher.getInstance("AES/GCM/NoPadding")',
            'KeyStore.getInstance("AndroidKeyStore")',
            "MAX_PLAYLIST_BYTES",
            "MAX_EPG_BYTES",
            "MAX_PLAYLIST_LINES",
            "MAX_CHANNELS",
            "MAX_PROGRAMMES",
            "MAX_REDIRECTS",
            "GZIPInputStream(raw)",
            'startsWith("<!DOCTYPE", true)',
        ):
            self.assertIn(required, self.repository)
        self.assertIn("next.host.lowercase(Locale.ROOT) == originalHost", self.repository)
        self.assertIn("effectivePort(next) == originalPort", self.repository)
        self.assertIn('originalScheme != "https" || next.protocol.equals("https", true)', self.repository)

    def test_recording_is_direct_ts_only_and_bounded(self):
        self.assertIn('return path.endsWith(".ts")', self.recorder)
        self.assertIn('urlPath.endsWith(".m3u8")', self.recorder)
        self.assertIn("MAX_RECORDING_BYTES", self.recorder)
        self.assertIn("next.host.equals(original.host, true)", self.recorder)
        self.assertIn("canonicalFile.parentFile != canonicalFolder", self.recorder)
        self.assertIn("keepPartial = true", self.recorder)
        self.assertIn('File(appContext.filesDir, "iptv-recordings")', self.recorder)

    def test_activity_exposes_real_source_pages_without_sample_content(self):
        for page in (
            "HOME", "LIVE", "GUIDE", "VOD", "RECORDINGS", "SEARCH",
            "PLAYLISTS", "SETTINGS", "MULTIVIEW", "PLAYER",
        ):
            self.assertIn(page, self.activity)
        for required in (
            "IptvRepository(this)",
            "IptvRecorder(this)",
            "showPlaylistDialog",
            "buildGuide()",
            "buildMultiview()",
            "renderPlayer()",
            "import android.widget.Toast",
        ):
            self.assertIn(required, self.activity)
        self.assertNotRegex(self.activity, r'IptvChannel\(\s*id\s*=\s*["\']')
        self.assertNotRegex(self.activity, r'IptvProgram\(\s*channelId\s*=\s*["\']')


if __name__ == "__main__":
    unittest.main()
