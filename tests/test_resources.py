"""Small, SDK-independent checks for both Android build paths."""
from collections import Counter
from pathlib import Path
import re
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / "app" / "src" / "main"
RES = MAIN / "res"
ANDROID = "{http://schemas.android.com/apk/res/android}"
PLACEHOLDER = re.compile(r"%(\d+\$)?(?:\.\d+)?([sdf%])")


def strings(directory):
    entries = ET.parse(RES / directory / "strings.xml").getroot().findall("string")
    result = {e.attrib["name"]: e.text for e in entries}
    if len(entries) != len(result):
        raise AssertionError(f"Duplicate resource in {directory}")
    return result


class StringsTest(unittest.TestCase):
    def test_resource_parity(self):
        english, chinese = strings("values"), strings("values-zh")
        self.assertEqual(english.keys(), chinese.keys())
        for key, value in english.items():
            with self.subTest(key=key):
                self.assertTrue(value and value.strip())
                self.assertTrue(chinese[key] and chinese[key].strip())
                self.assertEqual(
                    Counter(PLACEHOLDER.findall(value)),
                    Counter(PLACEHOLDER.findall(chinese[key])),
                )

    def test_app_languages(self):
        manifest = ET.parse(MAIN / "AndroidManifest.xml")
        app = manifest.find("application")
        self.assertEqual(app.get(ANDROID + "localeConfig"), "@xml/locales_config")
        locales = ET.parse(RES / "xml" / "locales_config.xml").getroot()
        self.assertEqual({e.get(ANDROID + "name") for e in locales}, {"en", "zh-CN"})
        for directory in ("values", "values-zh"):
            labels = strings(directory)
            self.assertEqual(labels["app_name"], "Wallpaper Duo")
            self.assertEqual(labels["language_en"], "English")
            self.assertEqual(labels["language_zh"], "简体中文")

    def test_java_string_references(self):
        available = strings("values").keys()
        for path in (MAIN / "java").rglob("*.java"):
            with self.subTest(file=path.name):
                code = path.read_text(encoding="utf-8")
                names = set(re.findall(r"(?<!android\.)\bR\.string\.(\w+)", code))
                self.assertFalse(names - available, names - available)
                self.assertNotRegex(code, r'"[^"\n]*[\u4e00-\u9fff][^"\n]*"')

    def test_build_metadata(self):
        manifest = ET.parse(MAIN / "AndroidManifest.xml").getroot()
        sdk = manifest.find("uses-sdk")
        gradle = (ROOT / "app" / "build.gradle.kts").read_text(encoding="utf-8")
        for name, value in {
            "versionCode": manifest.get(ANDROID + "versionCode"),
            "versionName": manifest.get(ANDROID + "versionName"),
            "minSdk": sdk.get(ANDROID + "minSdkVersion"),
            "targetSdk": sdk.get(ANDROID + "targetSdkVersion"),
        }.items():
            with self.subTest(prop=name):
                self.assertRegex(gradle, rf'(?m)^\s*{name}\s*=\s*"?{re.escape(value)}"?\s*$')
        self.assertIn('namespace = "dev.thor.duo"', gradle)
        self.assertIn('applicationId = "dev.thor.duo"', gradle)


if __name__ == "__main__":
    unittest.main()
