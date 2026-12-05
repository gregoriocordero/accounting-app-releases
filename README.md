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

## Example workbook

Every release from 1.2.6 on has `workbook-example.xlsx` under **Assets**. It is a small made-up workbook in the format that Import reads: the year sheets **2025** and **2026** (the columns Conto Corrente, Contanti and Libretto Postale, each with its Causale column; the opening balances in row 2, marked "saldo iniziale"; a Totali row at the end), the sheet **Titoli** (purchases and sales of investments) and, from 1.3.0, the sheet **Kraken** (crypto: the columns Data, Movimento, Importo and Corrispettivo; deposits and purchases and sales of made-up coins). Open it to see the layout your own workbook needs.

To try the app, copy it to the phone and import it in Import from Excel (the gear on Home, then Import from Excel) together with `rules-example.csv`. A later import of your own workbook replaces the rows it brought in.
