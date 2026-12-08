# TV Tools 1.95 on Samsung and Jio TV

Use the signed 1.95 beta debug APK from the latest handoff. It installs as `com.tvtools.app.debug`. Update the existing debug app in place to check that your layout, saved TVs, and completed setup survive. Use a fresh Android profile or a spare test device to check the first-launch view separately.

## Setup and language

- Open the app after updating. Expect Home and your saved devices. Open **Settings → Connection → Setup guide** or choose the guide in Home’s **More** menu. On a fresh profile, expect Welcome first. Change the language and theme, check the accent preview, and choose **Set up my TV**. Check that Back returns from the device picker to Welcome and that your choices survive reopening the app. Check Skip and the setup progress indicator.
- Select **Jio or another Android set-top box**. Keep the phone and Jio on the same LAN, enable the debugging control available on the Jio, and locate its current IP in its network details. Try discovery, then enter the current IP and `5555` manually if the box uses the legacy connection. If the TV shows a debugging authorization prompt, allow the phone and retry. The guide should report the Jio name after connection. Open its remote and try a direction key.
- On the same Jio, try a known closed port or turn TV debugging off briefly. Check advice and retry after restoring debugging. For a device with **Wireless debugging** and a code, try an expired code, then use a fresh code and its pairing port. The connection uses the separate port shown on the main Wireless debugging screen. Check that the LG and Samsung options explain which HDMI device the app can control.
- In Settings, switch from **System default** to a language you can identify. Confirm the guide, remote, and music screens switch along with Settings. Force-stop and reopen the debug app. Refresh a TV Tools widget and the playback notification, then repeat with System default. Keep the phone’s system language as it is for this check.

## Remote

- Open the Jio remote in the Circular, Classic, and Media skins. Confirm **Back**, **Home**, and **Menu** are on one row, and wait for the TV to respond to each. Some TV apps ignore the Menu key.
- In **Remote → Layout**, change navigation key height and spacing. Check the preview, try Cancel, then make and save a change. Reopen the remote. Set the other key columns to 1 and confirm the Back/Home/Menu row stays horizontal. Remove and reorder quick keys, then verify the strip and revisit the editor.
- Turn on **Reduced motion** and raise the app’s text size. Check that the three keys still fit, are named in TalkBack, and visibly react to a press. Try rapid directions, hold a direction and volume key, then release. Confirm repeated commands stop on release and the remote stays responsive. Restore your preferred settings when done.

## Home and beta information

- Open and close Home’s **More** menu by tapping outside and using Android Back. Check its grouped actions and scrolling with large text. Repeat with **Reduced motion** turned on.
- Turn off **TV preview on Home** in Settings → Appearance. The compact card should still show the TV and let you connect or pin it. Restart and check that the choice is remembered.
- Open the Home **Beta** badge to check the 1.95 notice and the planned 2.00 public release. Open **Support & other projects** from Settings and again from the first-run guide. Check the version, four project links, issue links, and the optional **Star on GitHub** action. Opening the target pages is enough to verify the links.
- On a GitHub build with a newer same-channel version available, restart the app and look for the update banner after setup. Dismiss it, then rotate or change language. The banner should stay dismissed for that launch. Reopen the updater manually and check that it shows the newer version. Repeat with the network unavailable and confirm startup still reaches the app.

## Music

- With the Jio remote working, open **Tools → Music**. Upload a small MP3 from the phone’s Downloads. If tapping a file previews it, long-press the file and tap **Select**. Watch the file name and progress, then check that the track is in the list. Tap **Play on TV**. If the Jio asks which player to use, choose one on the TV and listen for audio. Select another track and add it to the queue to check the selected, playing, and queued indicators and the next-track control.
- Open the picker, interrupt the TV connection, then return to TV Tools and restore the connection. Check that an ongoing attempt either finishes on the Jio or explains that it was interrupted. Retry on the Jio and confirm the track appears and plays. With a second saved TV, switch devices after the picker opens if possible and confirm the chosen file stays assigned to the original TV.
- For a failed attempt, record the visible message and what happened on the TV. Include whether discovery or manual connect was used, whether the TV authorization prompt appeared, and whether a file was selected before or after reconnecting.

## Setup references

- Google documents how to reveal Developer options, pair over the LAN, and identify the separate connection port. Its documented minimum for built-in Wireless debugging is Android 13 on TVs. [Developer options](https://developer.android.com/studio/debug/dev-options), [Wireless ADB](https://developer.android.com/tools/adb#wireless)
- Xiaomi’s instructions cover the Mi TV developer menu and ADB settings. The Redmi Smart TV X series and Xiaomi TV A Pro 75 2025 are examples of Android TV and Google TV models respectively. Verify the OS and available menus on the particular TV. [Xiaomi setup](https://www.mi.com/ph/support/article/KA-06513/), [Redmi X series](https://www.mi.com/in/redmi-smart-tv/specs), [Xiaomi TV A Pro 75](https://www.mi.com/global/support/faq/details/KA-267912/)
- Follow Amazon’s ADB steps on Fire OS models, such as the Fire TV Stick 4K Max 2nd Gen. Amazon also ships Vega OS devices, including the Fire TV Stick 4K Select. Check the exact device before following the Fire OS guide. [Amazon ADB guide](https://developer.amazon.com/docs/fire-tv/connecting-adb-to-device), [Amazon model and OS table](https://developer.amazon.com/docs/device-specs/identify-fire-tv-devices)
- Jio publishes network and settings guidance for its set-top boxes. The `5555` example comes from the earlier JHSD200 test on Android 11. Debugging options depend on the box’s firmware. [Jio set-top box help](https://www.jio.com/help/faq/jiofiber/set-top-box/)
- LG webOS and Samsung Tizen have their own developer connections. On an HDMI setup, the app connects to the supported box or stick running on that input. [LG webOS developer mode](https://webostv.developer.lge.com/develop/getting-started/developer-mode-app), [Samsung Tizen TV developer connection](https://developer.samsung.com/smarttv/develop/getting-started/using-sdk/tv-device.html)
