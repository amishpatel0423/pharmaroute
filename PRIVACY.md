# PharmaRoute privacy policy

Last updated: December 6, 2026

PharmaRoute is a route planner for pharmacy delivery drivers. This page explains what the Android app does with your data. There is no PharmaRoute server, no advertising and no analytics.

## Stored on your phone

Your stops (addresses, labels, phone numbers, notes, payment amounts), signatures, delivery events, delivery history and settings are kept in the app's private storage on your phone. API keys and the Discord bot token are stored encrypted. **Settings → Clear day** deletes the day's stops, signatures and events; delivered and failed stops are kept in your delivery history.

## Sign in with Google (optional)

If you sign in, the app receives your name, email address and Google account ID from Google. It keeps them on your phone to show who is signed in and to label your backup. They are not sent anywhere else.

## Google Drive backup (only when signed in)

While you are signed in, the app saves a backup to your own Google Drive, in a **hidden app folder** that only PharmaRoute can read. It does not appear in your Drive file list, and the app cannot see any of your other Drive files (it uses the `drive.appdata` permission only).

The backup contains your delivery history (address, label, status, failure reason, time, payment amount and distance for each finished stop) and your non-secret settings (pharmacy address, routing preferences). It never contains API keys, the bot token, signatures, phone numbers or delivery notes.

To delete the backup: in Google Drive on the web, open **Settings → Manage apps → PharmaRoute → Options → Delete hidden app data**. Signing out of PharmaRoute stops further backups.

## Google Maps

To plan routes, the app sends the coordinates of your start point and stops to Google's Routes API. While you type an address, the text you have typed is sent to Google's Places API to suggest matching addresses. The map on the route screen is provided by Google Maps. Turn-by-turn navigation opens in the Google Maps app. Google's privacy policy applies to these services: https://policies.google.com/privacy

## Discord (optional, set up by your pharmacy)

If your pharmacy connects the app to its Discord bot, the app receives queued stops from the bot and sends delivery updates back. Updates sent to Discord contain only the stop's label (for example a bag number or initials) or stop number, never names, medications or addresses.

## Sharing

PharmaRoute does not sell or share your data. The only data that leaves your phone is described above: to Google (sign-in, Drive backup, routing and maps) and to your pharmacy's Discord bot if one is set up.

## Contact

Questions: open an issue at https://github.com/amishpatel0423/pharmaroute/issues
