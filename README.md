# Accounting app: releases

This repository holds only the installable files (APK) of the Accounting app and their release notes. It contains no source code and no personal data.

## Install or update

1. On the phone, open the latest release under **Releases** and download `accounting-<version>.apk`.
2. Open the downloaded file. If Android asks, allow installs from your browser or file manager.
3. Tap **Install** (first time) or **Update**.

Updates keep your data: every release is signed with the same key and has a higher version number, so Android installs it over the existing app.

The app checks this repository once a day and offers new versions itself (the gear at the top right of Home, then Check for updates).

## Example rules file

Each release also has `rules-example.csv`, an example of the optional rules file used by Import. It lists every category key and some example rules, with notes on the format. Download it, change the rules to the words of your own workbook, and choose it at Import (the gear on Home, then Import from Excel). It contains no personal data.
