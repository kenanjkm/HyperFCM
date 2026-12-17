# Changelog

## 1.7.0

- "Play every notification sound" is now "Alert like stock Android". Android's own alert step is still in HyperOS, but a check for Xiaomi phones jumps over it. The module runs it again at its original place, for every app, not only the ones in your list. Nothing depends on System UI any more: no wait until the notification is drawn, no folding and no lock-screen rule, no 15-second vibration limit and no cut vibration patterns.
- What you turned off stays off, and Android's own rules (Do Not Disturb, silent updates, groups) apply. An app shown in the app list can be left out on its page; for any other app, turn the sound off in its notification settings.
- Notifications that only say a service is running and Xiaomi's island notifications (flashlight, delivery status) stay with HyperOS, because they would ring for nothing.
- A call's ringtone that does not loop stops at the update that says the call was answered.

## 1.6.1 and 1.6.0

- New option "Long, strong vibration", off by default: every notification that sounds vibrates twice for 1.2 seconds.

## 1.5.1

- The first notification of each channel after a restart now sounds reliably, too. Until now it still took System UI's slow way, and WhatsApp, which silently updates a message about 13 ms after posting it, lost its sound there. The sound switches of the channel are now read from System UI while the notification is still on its way, so a channel you switched off stays silent.

## 1.5.0

Fewer switches, same protection.

- "Alert even if HyperOS mutes it" and "Let notification sounds finish" are now one option, "Play every notification sound", and can be set per app. It follows the former; if you only used the latter, turn the new option on.
- Google Play services are always kept awake; the switch is gone, because push does not work reliably without it.
- "Critical app protection" is set on the page of each app only. An app without FCM that you protected earlier is listed there too.
- Removed: waking apps disabled by Ice Box, hiding the launcher icon (a hidden icon comes back when you open the app) and the Google address block hook, which HyperOS 4 never used.

## 1.4.0

- Notifications of allowed apps sound when they arrive. On Xiaomi builds Android's own sound step is skipped and System UI asks for the sound only after it has drawn the notification. The sound was lost when the app updated the notification silently in the meantime, or when System UI never drew it (for example after a chat bubble of the same app). Part of "Alert even if HyperOS mutes it"; Do Not Disturb, silent mode, silent channels and your own sound switches still apply. The first notification of each channel after a restart still takes the old way.

## 1.3.1

- Xiaomi reply box: the action buttons no longer show through the box while you type.

## 1.3.0

- New option "Xiaomi reply box", off by default: replying inside a notification uses HyperOS's own reply box for every app, also with the Android notification style. It can stay on together with the same option of XApps (XNotify); a box that is already Xiaomi's is left alone.

## 1.2.0

- New option "Pop up on the screen", per app or as a default, off by default. On the China ROM only apps on Xiaomi's lists may show a notification over the screen, and only they open in a floating window when you pull that notification down. Allowed apps now can do both. An app or channel whose pop-up you turned off stays off.

## 1.1.0

- New interface. The status page answers one question first: are notifications arriving? If not, it names the problem and offers the next step.
- Push counter: the status and app pages show how many pushes each allowed app received since the phone started, and when the last one came. It is kept in memory and only counts pushes that arrive anyway; it wakes nothing.
- Per-app choices: tap an app to set the lock screen, the sound and the background protection for that app alone. The switches in Settings are now the default for apps without their own choice, so nothing changes after the update.
- A diagnostic report can be shared as text. It contains no app names.
- The app says so when a restart is needed to activate an installed update.

## 1.0.6

- New option "Show allowed apps on the lock screen" (off by default): on the China ROM, System UI hides the notifications of apps outside Xiaomi's whitelist on the lock screen, for every channel you never set (this is why Telegram forks, Claude or Instagram did not appear there). For allowed apps an unset switch now counts as on, also for channels the app creates later; an app or channel you hid yourself stays hidden. Needs System UI in the LSPosed scope and a reboot.

## 1.0.5

- "Always alert for allowed apps" now also covers HyperOS's default sound rule: on the China ROM, System UI gives no sound or vibration to any channel you never set, unless the app is on Xiaomi's whitelist (this is why apps like Duolingo, Gmail or Claude stayed silent). For allowed apps an unset switch now counts as on; a sound or vibration switch you turned off in the app's notification settings still wins.

## 1.0.4

- New option "Let notification sounds finish": when an allowed app updates a notification right after it alerted (for example WhatsApp adding its summary), the sound and vibration play to the end instead of being cut off. Ringing calls and insistent alarms still stop at once.
- New option "Always alert for allowed apps": HyperOS System UI no longer silences an allowed app because it is hidden on the lock screen or folded as unimportant. Do Not Disturb, silent and vibrate mode, silent channels and your per-app sound settings still apply. Add System UI (com.android.systemui) to HyperFCM's LSPosed scope and reboot.
- Both options are off by default. Neither adds wakelocks, alarms or periodic work.

## 1.0.3

- Frozen push apps (Telegram and similar) get their messages on time on the CN ROM. With the "global freezer policy" option on, HyperFCM also turns on the ROM's global network control for frozen apps (`config_greezer_global_net_enable`), which the CN ROM ships off. The ROM then closes a frozen app's sockets, so its server falls back to FCM instead of holding messages until the app is opened.

## 1.0.2

- Hooks no longer risk a deadlock with system_server locks during the first config load.
- Without a config, hooks retry with a growing delay (1 min to 1 h) instead of asking the app on every call.
- Boot setup waits for the user to unlock instead of checking every 5 seconds.
- Boot guard: a boot counts as finished 2 minutes after boot completes; a clean shutdown also resets the count.
- Permission dialogs open one after another (app list, notifications, Icebox), so the notification request is no longer lost.
- The hook alert only shows again when a different set of hooks fails.
- A warning appears once if a settings save reached only one of its two stores.
- No wakelocks, alarms or periodic work were added.

## 1.0.1

- Critical app protection lists every app again: HyperFCM now asks for the HyperOS "read installed apps" permission, reloads the list each time the dialog opens and shows how to grant the permission if HyperOS still hides apps.

## 1.0.0

First release.

- New interface built with [Miuix](https://github.com/compose-miuix-ui/miuix), new icon, English / Turkish / Chinese.
- Boot guard: after three boots in a row that do not finish, the module stops installing its hooks until you turn them back on in the app.
- Hook status shows, per hook group, how often the system has called it since boot, and warns when a group on an always-busy path is never called.
- PowerKeeper hooks (sleep-mode mobile data, GMS DNS block) report their status too.
- Two layers against the Greeze GMS limit (`triggerQuickFreezeAction`, `triggerGMSLimitAction`).
