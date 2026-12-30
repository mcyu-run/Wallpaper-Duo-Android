<div align="center">

# Wallpaper Duo

### Two screens. One live wallpaper.

Share directly from **Wallpaper Engine** on Android. Frame it once and watch both screens play in sync.

<img src="docs/badges.svg" width="380" alt="Android 11+ · MPKG import · 15, 30 or 60 FPS">

[简体中文](README.zh-CN.md) · [Start](#from-wallpaper-engine-to-both-screens) · [Formats](#supported-wallpapers) · [Library](#my-wallpapers) · [Playback](#playback-and-power) · [Setup](#screen-setup) · [Build](#build-from-source)

<img src="docs/linked.svg" width="900" alt="Animated illustration of one sunset on the left and the same river flowing across a handheld’s two screens on the right">

<sub>Linked mode illustration · One scene across the hinge</sub>

</div>

## From Wallpaper Engine to both screens

**One file drives both displays.** In Linked mode, both screens share a playback clock. A shooting star can streak past the hinge and continue on the second screen in one smooth motion. Adjust the crop whenever you like, without splitting or re-encoding the video.

1. **Share the file.** In the Wallpaper Engine Android app, long-press a wallpaper and choose **Share file**. Pick **Wallpaper Duo** in the Android share sheet and tap **Import**.
2. **Frame both screens.** Choose **Linked → Both**. Drag to pan and pinch to zoom. Set **Gap** to the distance between the two lit edges, including the hinge and bezels.
3. **Check the motion.** Tap **Preview** to watch both displays together. Tap either screen to return. Choose **Top** or **Bottom** to fine-tune just that screen.
4. **Set it once.** Tap **Set live wallpaper** and confirm in Android. Once Wallpaper Duo is active, **Save** updates the home screen directly.

> [!TIP]
> **Already using Separate mode?** A shared file goes to the selected screen. Switch to **Linked**, tap the current wallpaper name and pick the import from your library. You only need to share it once.

## Supported wallpapers

| Source | File or folder | What you can use |
| --- | --- | --- |
| **Wallpaper Engine for Android** | `.mpkg` | Share directly or open a saved package. Supports video, still images and compatible 2D scenes. |
| **Local video** | `.mp4` | Silent looping playback. Both screens can use the same video. |
| **Still image** | `.jpg`, `.jpeg`, `.png`, `.webp` | Frame a single image across both displays or choose independent crops. |
| **Desktop scene** | `scene.pkg` | Open a compatible 2D scene and toggle individual layers. |
| **Zipped project** | `.zip` | Include one scene project with its assets and `scene.pkg` or scene JSON. |
| **Unpacked project** | Project folder | Choose **Folder** and select the directory containing the scene and its assets. A JSON file alone has no textures. |

Use **＋ File** for a local file. A mobile package can also play an embedded `.webm` or `.m4v` video when its project metadata points to that file. Video playback depends on the device’s codecs.

<details>
<summary><b>Which Wallpaper Engine effects work?</b></summary>

Wallpaper Duo is an independent renderer. It supports 2D layers, transforms, frame sequences and some skeletal animations. Use **Layers** to hide individual objects, even if they share a texture. **Done** updates the preview. **Save** applies it.

Stars, fog, petals, embers, holograms and spectrum rings are approximations. Rings follow the animation clock without recording audio. Scripts, text layers, custom shaders, full particle simulations and 3D models are unsupported. If a scene relies on these features, an MP4 version preserves the baked-in effects.

The puppet renderer reads single-mesh `MDLV0019` models with `MDLS0002` poses and looping `MDLA0005` tracks. Other layouts may appear as flat textures.

</details>

## My wallpapers

Tap the **wallpaper name** to open the gallery. The selected wallpaper appears first with a green outline and a label for the original, a smaller copy or a frozen frame. Filter by **Video**, **Scene** or **Image**, or search by name, source or format. Try `Wallpaper Engine`, `MPKG` or `PNG`.

Importing the same file or project folder again selects its existing entry. Renaming a file does not make a new entry. An edited project can be imported alongside the earlier version.

Each card shows the source, type, format and file size. Long-press for the original size, copy size and total local storage. Earlier versions did not record how a wallpaper arrived, so the app infers the source from the files. Scenes without a preview show a type icon.

## Playback and power

Open **Playback**, choose a preset and an idle timeout, tap **Done**, then tap **Save** in the editor.

| Preset | Render limit | Default idle behavior |
| --- | --- | --- |
| Performance | 60 FPS | Stay at full rate |
| Balanced | 30 FPS | Drop to 10 FPS after 1 minute |
| Power saver | 15 FPS | Drop to 10 FPS after 30 seconds |

- **Per-screen pause** stops drawing on a display when Android reports its wallpaper hidden or the display turns off. The other screen keeps playing. Duo releases the player when no visible wallpaper or preview needs it.
- **Low memory** pauses playback and releases players and textures while keeping the last frame on screen when possible. Playback resumes after at least 15 seconds of stable memory. Duo keeps a small wallpaper image for each display in its private cache for use when Android recreates a surface. If Android switches to the default wallpaper, tap **Set live wallpaper** and confirm again.
- **Idle timing** can be set to 15 or 30 seconds, 1, 2, 5 or 10 minutes, or disabled. Returning home or receiving a touch restores the normal rate. Some launchers omit touch events. Transparent windows can leave the wallpaper visible. The limit applies to rendering, and video decoding may continue at the source rate.
- **Create smaller copy** saves a separate silent MP4 with a long edge of 640, 960, 1280 or 1920 pixels, subject to device codec support. Tap **Use copy** to switch. You can switch back to the original, save and delete the smaller file.
- **Freeze → Save** keeps a still with both crops. Linked screens share a single frame. In Separate mode you can freeze one display. Tap **Resume** and save to play again.
- **Playback → Android wallpaper** opens the system picker or restores the device default. With the main display frozen, you can also hand its crop to Android as a static wallpaper. Android may crop or mirror it on other displays. Use **Set live wallpaper** to reactivate Duo.

## Screen setup

<div align="center">
  <img src="docs/editor-en.png" width="800" alt="Wallpaper Duo editor with side-by-side displays, separate framing controls, gap adjustment and preview">
  <br>
  <sub>The English editor with two side-by-side displays and the built-in Aurora gradient.</sub>
</div>

### Line up a horizon across the hinge

Open **Screens** and choose **Stacked** or **Side by side**. Swap the order if needed. Start with **Both** and line up a clear landmark, such as a shoreline. Increase **Gap** until the line looks like it continues behind the frame. A gap of zero joins the two edges directly.

### Set a crop for each orientation

Wallpaper Duo reads the portrait and landscape dimensions of each display automatically. Tap **↻** below a preview to frame the other orientation without turning the device. Tap again to follow the screen. **Save** remembers both crops. The home screen always uses the actual orientation of each display.

- **Linked framing.** The whole scene remembers all four orientation combinations. Each screen’s fine adjustments follow its own orientation, even when only the other screen rotates.
- **Optional calibration.** Under **Screens**, enable **Calibrate sizes manually** to override the long edge, short edge or diagonal. Leave fields blank for automatic sizing.
- **Independent wallpapers.** In **Separate**, select each display and tap the wallpaper name to choose a different video, image or scene.
- **Motion.** Select a target of **15, 30 or 60 FPS**. The motion switch controls scene animation. Videos keep playing.
- **Language.** Choose **Follow system**, **简体中文** or **English** under **Language**. Switching keeps your current draft.

<details>
<summary><b>On a phone or connecting an external screen?</b></summary>

**Screens → Mode → Auto-detect** opens a single preview on a phone. Connecting a public secondary display enables the dual layout. Pick a display by name if several are available. When it disconnects, the linked source or primary wallpaper fills the phone.

Choose **Single** to keep one crop or **Dual** to simulate a second screen in the editor. A simulated panel only appears in the editor.

<div align="center"><img src="docs/phone-en.png" width="246" alt="Single-screen portrait editor on Android"></div>

</details>

### Device support

Requires **Android 11+**, **OpenGL ES 3.0** and system live wallpapers. Dual playback requires [a wallpaper surface on each Android display](https://source.android.com/docs/core/display/multi_display/system-decorations#wallpapers).

| Setup | What to expect |
| --- | --- |
| **AYN Thor** | Tested on hardware. Defaults to 6.00″ and 3.92″ with an estimated 20.2 mm gap. |
| **Other dual-screen devices** | Use Auto-detect, then check the arrangement and gap. The default gap is zero. Firmware support varies. |
| **Phones and tablets** | Single-screen editing and live wallpaper. Tested on an Android 13 phone emulator. |
| **Mirroring or one foldable canvas** | Android exposes one wallpaper target. Use Single mode. |

<details>
<summary><b>Sharing, launcher backgrounds and local storage</b></summary>

**Missing from the share sheet?** Choose the file-sharing action in Wallpaper Engine and expand the Android app list. You can also save the `.mpkg` and open it with **＋ File**.

**Preview works but one home screen stays unchanged?** Set both launcher backgrounds to the system wallpaper. In Cocoon, check the main and external screens separately. A launcher’s own video can cover the system wallpaper.

**Where did the import go?** Wallpaper Duo keeps a private local copy. Long-press an unused library entry to remove the copy. The original stays in place. The import limit is 1.5 GiB per file or folder, subject to available storage.

</details>

## Build from source

The default build includes the procedural **Aurora** gradient.

Install JDK 17, Android SDK Platform 35 and Build Tools 35.0.0. Set `JAVA_HOME` and `ANDROID_HOME`. Open the project in Android Studio or run the Gradle wrapper.

```sh
./gradlew :app:assembleDebug
```

On Windows use `.\gradlew.bat :app:assembleDebug`. The debug APK is in `app/build/outputs/apk/debug/`.

<details>
<summary><b>Python build, signing and developer notes</b></summary>

With Python 3.9+ and the SDK above, `python build.py` builds and verifies `build/wallpaper-duo.apk` without downloading Gradle dependencies. Run `python build.py --help` for tool paths and optional local presets.

The script generates a signing key and password in `build/signing/`. Back up both securely or set `--signing-dir` outside the checkout. Updates require the same signing key. Gradle debug builds and independently signed builds use different keys.

In the [Android source](app/src/main/java/dev/thor/duo), `Screens` and `PanelLayout` handle display measurements and framing. `MainActivity` and `Monitor` drive editing and preview. `Config` keeps drafts separate from saved settings. `AppLanguage` selects the locale. `DuoService` and `Hub` manage wallpaper rendering. `Library`, `Pack`, `Scene` and `Tex` handle import and decoding. See also the [shaders](app/src/main/assets).

Run `python -m unittest discover -s tests -v` to check display layouts, translations and build metadata. See the [device checklist](docs/testing.md) for hands-on tests.

</details>

## License

Wallpaper Duo is available under the [MIT License](LICENSE). The Gradle Wrapper retains its upstream license. Imported wallpapers remain subject to their respective licenses.
