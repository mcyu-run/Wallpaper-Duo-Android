"""Exercise crop and playback calculations with no Android runtime."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest


ROOT = Path(__file__).resolve().parents[1]


def jdk(command):
    home = os.environ.get("JAVA_HOME")
    return str(Path(home) / "bin" / command) if home else command


class GeometryTest(unittest.TestCase):
    def test_playback(self):
        with tempfile.TemporaryDirectory() as dest:
            subprocess.run([
                jdk("javac"), "-encoding", "UTF-8", "--release", "8", "-d", dest,
                ROOT / "app/src/main/java/dev/thor/duo/Playback.java",
                ROOT / "tests/PlaybackTest.java",
            ], check=True)
            subprocess.run([
                jdk("java"), "-cp", dest, "dev.thor.duo.PlaybackTest"
            ], check=True)

    def test_display_layouts(self):
        with tempfile.TemporaryDirectory() as dest:
            subprocess.run([
                jdk("javac"), "-encoding", "UTF-8", "--release", "8", "-d", dest,
                ROOT / "app/src/main/java/dev/thor/duo/PanelLayout.java",
                ROOT / "tests/PanelLayoutTest.java",
            ], check=True)
            subprocess.run([
                jdk("java"), "-cp", dest, "dev.thor.duo.PanelLayoutTest"
            ], check=True)
