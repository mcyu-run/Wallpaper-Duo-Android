# Device checklist / 设备测试清单

Use a device or emulator in both landscape and portrait orientations. Use a dual-screen device for the physical checks. For upgrade tests, sign both APKs with the same key.

| Check | Expected result |
| --- | --- |
| Install on a fresh profile, then launch Wallpaper Duo | The editor follows the system locale. Unsupported system languages use English. |
| Select **Bottom**, change pan and zoom, select 60 FPS and switch languages without saving | The same target, framing, frame rate and source are still selected. Text, including the preview status, changes language. |
| Open **Help** and **My wallpapers**, then cancel a file selection | UI text follows the selected language. User file names stay intact. |
| Switch to **简体中文**, close the app and relaunch | The editor remains in Chinese. Unsaved edits have not changed the active wallpaper. |
| Select **跟随系统** | The editor returns to the device language. On Android 13+, the system app-language override is cleared. |
| Save a custom layout in the previous version, install the update and reopen | Existing settings and library entries survive the upgrade. |
| Preview a linked video on both panels, then change **Gap** | The two crops use the same playback clock. Increasing the gap hides more of the middle of the image. |
| Set separate images on the two screens and save | Each panel shows the selected source when both launcher backgrounds use the system wallpaper. |

## Library, playback and power

- Share a video MPKG and an image MPKG. Import a local JPEG, an MP4 and a scene folder. Check source labels, type filters, size details, search and the selected card in both languages. Compare sizes against the actual source and local copy. Check a scene without a preview and an older import without origin metadata.
- Create a smaller video copy. Cancel once and retry. Confirm that creation alone leaves the original selected. Select the copy, save and relaunch. Check that the original still plays after switching back and deleting the copy.
- Freeze after a video change. Confirm the first frame is visible before capture, both linked crops line up, and a restart keeps the still. In Separate mode freeze just one screen and check the other continues. Resume and save. Verify that a static desktop submits no repeated buffers.
- Use a test profile for system wallpaper changes. Cancel the system confirmation, then try the frozen main crop and the Android default. Verify the system service takes over. Re-enable Duo through the wallpaper picker.
- Check all three render limits with a moving scene. Set the idle timer to 15 seconds and check for 10 FPS on the wallpaper surface. Return home or send a launcher touch to restore the rate. Disable the timer and repeat.
- Cover one display with an opaque app and check that its wallpaper surface stops submitting frames while the other continues. Cover both and check that the player is released. Repeat with a screen off and no foreground preview.

## Low memory

- On an Android 13 test device, play a linked video, cover the top display and leave the bottom desktop visible. Run `adb shell am send-trim-memory dev.thor.duo RUNNING_CRITICAL`. Check the last frame stays visible, touching the launcher does not restart playback, and the wallpaper resumes after memory has remained healthy for at least 15 seconds. Check `adb logcat -s Duo` for both transitions.
- Repeat with independent videos. Turn the display off and on during the pause. Check for a small cached crop on the recreated surface, then full playback. Change the crop and save. Confirm a subsequent restart never shows the old crop. A missing cache can show Aurora briefly.
- A trim callback tests resource release. For an actual low-memory exit, also check `adb shell dumpsys activity exit-info dev.thor.duo` and `adb shell dumpsys wallpaper` to distinguish service restart from system wallpaper replacement.

## Rotation checks

- On a phone, leave landscape at 100% and set portrait to 150% using the button under the preview. Save in portrait simulation. The landscape home screen should remain at 100%. Rotate twice and restart to check that each crop returns.
- On a pair of screens, try all four orientation combinations with different linked crops. Rotate only one display. Check that the other panel retains its local zoom and pan. Repeat in Separate mode.
- Check a round subject on the live wallpaper when the wallpaper picker and launcher use different orientations. The subject must stay circular. Test with and without manual edge calibration.
- Upgrade from 1.4.0 with a saved linked crop, gap and separate crops. Confirm the previous values seed each orientation. Reset just one orientation and check the other one is intact.

## Display checks

- Start with one display in Auto-detect. Check the portrait editor has one preview and no gap, second panel or linked/separate controls. Pan and zoom, open the full-screen preview, then set the live wallpaper. Verify the crop on the home screen.
- Attach and disconnect a public display in Auto-detect. Verify the editor goes from one panel to two and back. Repeat with separate sources and check the primary wallpaper is used on disconnect.
- Force Single with two displays connected. Confirm there is one crop. Force Dual with one display and verify that only the editor simulates the second panel.

- Attach a public display that has a different name and resolution. Verify the detected dimensions and preview, then disconnect it while previewing.
- Change just one diagonal and switch the display order. Save, restart, rotate and confirm that only the fields left blank follow the device.
- Reset calibration to auto. Switch between stacked and side-by-side, and confirm the visible seam matches the gap and the crop labels follow the new order.
- Upgrade from 1.3.1 and verify that the previous gap is converted from reference pixels to tenths of a millimetre. Check that Reset crop keeps calibration.

## Scene checks

- Load a project with a planar puppet. Verify that parts of the texture atlas form a continuous character at rest and during motion. Look for detached body parts and stray pieces at the edges.
- Hide a duplicate in **Layers** and cancel. It should reappear. Hide it again, choose **Done**, switch languages and confirm the draft survives. Save and reopen to check persistence.
- Compare the same frame on the two displays. Skeletons and particles must use the same clock. Turn motion off and check for a stationary pose.
- Check that hiding a layer in one imported project leaves a second project with the same object numbers untouched.

## 真机回归

1. 在旧版选择一套自定义取景，保存后用相同签名的新版覆盖安装。重新打开，检查素材库和取景。
2. 仅调整下屏，修改缩放、水平位置和帧率，先不保存。依次切换英文、简体中文和跟随系统，确认选择、数值和素材均未改变。
3. 切换语言后查看帮助、素材库和预览状态。重新启动应用，确认语言选择仍生效，桌面配置没有被草稿覆盖。
4. 在双屏设备上用同一视频检查两屏联动、屏间距和预览退出。再用两张不同图片检查独立设置，确保两屏启动器均显示系统壁纸。
5. 在竖屏手机上以自动识别模式启动，确认只有一块预览且不显示屏间距。调整取景，检查全屏预览和系统桌面。
6. 上屏用其他应用遮住壁纸，下屏留在桌面。按上面的命令模拟严重内存压力，检查下屏保持画面、触摸不会提前恢复，内存稳定后自动继续。分别验证双屏联动、独立播放和暂停期间息屏再点亮。若系统已改用内置壁纸，记录退出原因和壁纸服务状态。
7. 在自动识别模式下接入和断开副屏，检查布局切换、主屏素材和取景。强制单屏后接入外屏，应保持单屏取景。
