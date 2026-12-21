"""Check import identity using equal-size fixtures and the same code Android calls."""
import os
from pathlib import Path
import subprocess
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[1]


class ImportIdentityTest(unittest.TestCase):
    def test_source_content(self):
        with tempfile.TemporaryDirectory() as tmp:
            dest = Path(tmp)
            source = dest / "IdentityCheck.java"
            source.write_text("""
package dev.thor.duo;
import java.io.*;
import java.nio.file.*;
class IdentityCheck {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        Path root = Paths.get(args[0]);
        Path image = root.resolve("image.png");
        byte[] original = {0,1,2,3};
        Files.write(image,original);
        String key = new ImportIdentity(root.toFile(),false).key();
        check(key.equals(new ImportIdentity("image.png",4).key(new ByteArrayInputStream(original))));
        Files.write(root.resolve("small.mp4"),new byte[]{1});
        check(key.equals(new ImportIdentity(root.toFile(),false).key()));
        Files.write(image,new byte[]{0,1,2,4});
        check(!key.equals(new ImportIdentity(root.toFile(),false).key()));
        Path project = Files.createDirectory(root.resolve("project"));
        Files.write(project.resolve("scene.pkg"),original);
        Files.createDirectory(project.resolve("textures"));
        Files.write(project.resolve("textures/a.png"),original);
        check(ImportIdentity.wasFolder(project.toFile(),""));
        String folder = new ImportIdentity(project.toFile(),true).key();
        Files.write(project.resolve("video.partial"),original);
        check(folder.equals(new ImportIdentity(project.toFile(),true).key()));
        Files.move(project.resolve("textures/a.png"),project.resolve("textures/b.png"));
        check(!folder.equals(new ImportIdentity(project.toFile(),true).key()));
    }
}
""", encoding="utf-8")
            jdk = Path(os.environ.get("JAVA_HOME", "")) / "bin"
            def tool(name):
                return str(jdk / name) if os.environ.get("JAVA_HOME") else name
            subprocess.run([tool("javac"), "--release", "8", "-d", tmp,
                            ROOT / "app/src/main/java/dev/thor/duo/ImportIdentity.java",
                            source], check=True)
            subprocess.run([tool("java"), "-cp", tmp, "dev.thor.duo.IdentityCheck", tmp],
                           check=True)
