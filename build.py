"""Build a signed Wallpaper Duo APK with a JDK and the Android SDK. No Gradle downloads."""
import argparse
import os
from pathlib import Path
import secrets
import shutil
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parent
MAIN = ROOT / "app" / "src" / "main"
EXE = ".exe" if os.name == "nt" else ""


def run(tool, *args, env=None):
    subprocess.run([str(tool) + EXE, *map(str, args)], check=True, env=env)


def arguments():
    parser = argparse.ArgumentParser(description=__doc__)
    sdk = Path(os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or ".")
    java = os.getenv("JAVA_HOME")
    parser.add_argument("--jdk", type=Path, default=Path(java) if java else None)
    parser.add_argument("--platform", type=Path,
                        default=sdk / "platforms" / "android-35" / "android.jar")
    parser.add_argument("--tools", type=Path, default=sdk / "build-tools" / "35.0.0")
    parser.add_argument("--signing-dir", type=Path, default=ROOT / "build" / "signing")
    parser.add_argument("--project", type=Path, help="Optional directory with scene.pkg")
    parser.add_argument("--movie", type=Path, help="Optional local MP4 for the linked preset")
    parser.add_argument("--out", type=Path, default=ROOT / "build" / "wallpaper-duo.apk")
    args = parser.parse_args()
    if not args.platform.is_file() or not (args.tools / "lib" / "d8.jar").is_file():
        parser.error("Install Android platform 35 and Build Tools 35.0.0 or set --tools and --platform.")
    if args.project and not (args.project / "scene.pkg").is_file():
        parser.error("--project must contain scene.pkg")
    if args.movie and not args.movie.is_file():
        parser.error("--movie must point to a local MP4")
    return args


def stage_assets(args, dest):
    shutil.copytree(MAIN / "assets", dest)
    if args.project:
        for name in ("project.json", "scene.pkg"):
            if (args.project / name).is_file():
                shutil.copyfile(args.project / name, dest / name)
    if args.movie:
        shutil.copyfile(args.movie, dest / "master.mp4")


def compile_app(args, tmp, jdk):
    for name in ("classes", "gen", "dex"):
        (tmp / name).mkdir()
    stage_assets(args, tmp / "assets")
    aapt = args.tools / "aapt2"
    run(aapt, "compile", "--dir", MAIN / "res", "-o", tmp / "res.zip")
    apk = tmp / "base.apk"
    # Gradle gets the package from namespace. Standalone aapt2 needs it in the manifest.
    manifest = tmp / "AndroidManifest.xml"
    source = (MAIN / "AndroidManifest.xml").read_text(encoding="utf-8")
    manifest.write_text(source.replace("<manifest ", '<manifest package="dev.thor.duo" ', 1),
                        encoding="utf-8")
    run(aapt, "link", "-I", args.platform, "--manifest", manifest,
        "-A", tmp / "assets", "-0", "pkg", "-0", "mp4", "--java", tmp / "gen",
        "-o", apk, tmp / "res.zip")
    files = sorted((MAIN / "java").rglob("*.java")) + sorted((tmp / "gen").rglob("*.java"))
    run(jdk / "javac", "-encoding", "UTF-8", "--release", "8", "-cp", args.platform,
        "-d", tmp / "classes", *files)
    run(jdk / "jar", "cf", tmp / "classes.jar", "-C", tmp / "classes", ".")
    run(jdk / "java", "-cp", args.tools / "lib" / "d8.jar",
        "com.android.tools.r8.D8", "--min-api", "30", "--lib", args.platform,
        "--output", tmp / "dex", tmp / "classes.jar")
    with zipfile.ZipFile(apk, "a") as archive:
        archive.write(tmp / "dex" / "classes.dex", "classes.dex")
    run(args.tools / "zipalign", "-f", "-p", "4", apk, tmp / "aligned.apk")


def sign(args, tmp, jdk):
    directory = args.signing_dir
    directory.mkdir(parents=True, exist_ok=True, mode=0o700)
    key = directory / "duo.p12"
    password = directory / "local-password"
    if key.exists() != password.exists():
        raise SystemExit("Incomplete signing directory. Restore the matching key and password.")
    if not key.exists():
        with password.open("x", encoding="ascii") as file:
            file.write(secrets.token_hex(24))
        password.chmod(0o600)
        run(jdk / "keytool", "-genkeypair", "-alias", "duo", "-keystore", key,
            "-storepass:file", password, "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "10000", "-dname", "CN=Duo Local")
    signer = args.tools / "lib" / "apksigner.jar"
    signed = tmp / "signed.apk"
    run(jdk / "java", "-jar", signer, "sign", "--ks", key,
        "--ks-pass", "file:" + str(password), "--v4-signing-enabled", "false",
        "--out", signed, tmp / "aligned.apk")
    run(jdk / "java", "-jar", signer, "verify", "--verbose", signed)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(signed, args.out)


def main():
    args = arguments()
    jdk = args.jdk / "bin" if args.jdk else Path(".")
    build = ROOT / "build"
    build.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=build) as path:
        tmp = Path(path)
        compile_app(args, tmp, jdk)
        sign(args, tmp, jdk)
    print(args.out, args.out.stat().st_size, "bytes")


if __name__ == "__main__":
    main()
