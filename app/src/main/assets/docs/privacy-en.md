# Miga privacy policy

Last updated: 1 January 2027.

Miga is a family recipe book and shopping list app. This document explains what data the app handles, where it goes and what control you have over it.

## Summary

- **Your data lives on your device.** Miga has no user accounts and your recipes are not kept on the developer's servers, except for the encrypted links you create to share them (see below).
- **No analytics, ads or tracking.** The app includes no third-party SDKs to measure usage, show ads or identify you.
- **Internet connections are optional.** They only happen when you use a feature that needs them: AI with your own key, Open Food Facts, the packs catalogue, importing from a web page or a sync server you host yourself.
- **We do not sell or share data** for commercial purposes.

## What data the app stores and where

Recipes, books, photos, personal notes, categories, tags, kitchen equipment, ratings, shopping lists, templates, supermarkets and settings are stored **in your device's internal storage**.

The Google Gemini, Anthropic, OpenAI, DeepSeek, Mistral, Groq or OpenRouter API keys (and that of any OpenAI-compatible server you set up) you enter are stored only on your device, **encrypted** with a key from Android's secure keystore that never leaves the phone, and are used only to call the provider you choose. With **Connect with OpenRouter** you log in on the OpenRouter website (Miga never sees your password); OpenRouter returns to a page on miga.calamares.org with a single-use code, which the page hands to the app without storing or sending it anywhere, and the app exchanges it for a key directly with OpenRouter.

If Android backup is turned on, the system may include this data (recipes, photos and settings) in the backup managed by your Google account, as with any other app. Miga has no access to that backup. API keys stay encrypted and cannot be read on another device: after restoring on a new phone you will need to enter them again.

## Permissions

- **Internet**: only for the connections described in the next section.
- **Microphone**: to dictate recipe steps and list items. Recognition is done by Android's speech service in the language you choose; Miga receives the text, not the audio, and does not store it.
- **Camera**: to scan product barcodes and QR codes of lists or invitations. The image is processed on the device and is neither stored nor sent. Recipe photos are taken with the system camera app; Miga only receives the resulting file.
- **Notifications**: to show the progress of an AI task that keeps working when you leave the app or turn off the screen, and to tell you when it finishes, and for the alert of the cooking mode timers. You can deny it; the task still completes.
- **Exact alarms**: so cooking mode timers ring on time even with the screen off. If you do not allow it, they may ring a little late.
- **Foreground service**: keeps a running AI task alive while it is in the background. It only works while that task lasts and always shows its notification.
- **Biometrics**: if you turn on the lock, verification is done by Android. Miga only receives a "yes" or a "no"; it never sees your fingerprint or face.

## Network connections and who data is shared with

All of them start from an action of yours or a feature you have turned on. None goes through a server of the Miga developer: there is no such server.

1. **AI features (optional, with your own key).** What each feature needs is sent to the provider you set up (**Google Gemini**, **Anthropic Claude**, **OpenAI**, **DeepSeek**, **Mistral**, **Groq** or **OpenRouter**, which in turn forwards it to the provider of the model you choose; or the **OpenAI-compatible server** whose address you enter, which may be your own):
   - **Recipes from photos**: the photos you choose. Cropping the dish photo is then done on your device.
   - **Improving a photo**: the photo you choose. The assistant only suggests colour, brightness and sharpness adjustments, which are applied on your device.
   - **Recipes from a web page**: the text of the page.
   - **Recipes from YouTube videos** (when neither the description nor the linked website has the recipe in the standard format): with Gemini, the video's address, which Google analyses (what is said and what is shown), with its title and description; with other providers, only the description or the text of the linked website.
   - **Recipes from Instagram videos** (when the post's text has no recipe): that text and the audio of the video, which Gemini listens to or the speech-to-text service of OpenAI, Groq or Mistral transcribes. Claude, DeepSeek and OpenRouter do not receive it.
   - **Find a recipe with AI**: the name and description of the dish.
   - **Health rating, nutrition estimate and substitutes**: the recipe's ingredients and steps.
   - **Improving recipes** (one or several): the name, ingredients, steps and notes of each recipe.
   - **Tidying up content**: the names of your recipe categories, equipment, tags, ingredients and product categories, how many recipes use each one, and the ones the app comes with.
   - **Cleaning up dictated text**: the text you dictated.
   - **Ideas**: a summary of your recipes (name, category, tags, time, main ingredients, equipment, whether it is a favourite and how many times you have cooked it), the options you choose, your question and the earlier questions of that conversation.

   Providers are used in the priority order you choose: if one fails or cannot read images, the same request is sent to the next one. How that data is handled is subject to each provider's terms for your key (some free OpenRouter models may use requests for training; DeepSeek processes and stores data on servers in the People's Republic of China; Mistral processes it in the European Union; with your own server, data only goes there). Without a key nothing is sent. The OpenRouter model list is downloaded from its public catalogue without sending any of your data; the Gemini, Claude, OpenAI, DeepSeek, Mistral, Groq and custom server lists are requested from each provider with your key, without sending any other data. You can turn off all AI features, or only the automatic health rating or nutrition estimate, in Settings → Artificial intelligence. AI-generated content is labelled in the app, may contain mistakes and can be reported.
2. **Open Food Facts.** When you scan a barcode or search for a product by name, that code or text is sent to Open Food Facts (an open database, no account) to get the product's name, photo and details. Product photos are downloaded from its servers. Open Food Facts data is licensed under the ODbL.
3. **Recipe packs catalogue.** When you open the catalogue or install a pack, a public listing and the pack file are downloaded from miga.calamares.org (or from the alternative catalogue you set up). None of your data is sent.

   With the official catalogue, the app also reads from miga-stats.calamares.org how many times each pack has been installed and, when you install a new one (not when updating it), sends there only the pack's identifier to add one install. No data about you or your device is sent. To count each install only once a day, the server keeps an encrypted fingerprint of the date, your IP address and the pack, which cannot be turned back into the IP and is deleted every day; only totals per pack and day are kept. You can turn it off in Settings → Recipe packs → Contribute to the install counter.
4. **Your own sync server (optional).** If you add a connection to a server you host yourself (miga-server), the books, recipes and photos you link and, if you turn it on, the shopping list (with the name you set as author) are sent only to that server. The app syncs when it opens, periodically in the background and every few seconds while you view a shared list. QR invitations contain the server address, the shared space and an access token: whoever scans the code can read and change that space. If the server uses http:// outside your local network, the app warns you that the connection is not encrypted. With each request the app sends your server the phone's make and model (for example "Google Pixel 8", with no device identifier) so its administrator knows which phone each connection comes from; if the server asks and you type it, also the name you give it ("What's your name?"). Books you keep "Online" are browsed on demand: the app sends your server what you search and filter in them and asks it for the recipes you open; it keeps on the phone the last recipes opened and the ones you download to use offline. Your favourites and ratings of those recipes stay on the phone.
5. **Import from a URL.** The app downloads the page you enter and, if it carries the recipe in the standard format (schema.org), its photo too. Only when it does not, and you use AI, is the page text sent to the chosen provider (see point 1). For an Instagram post it also downloads its version for embedding in websites (for the photo without the play button) and, if the text has no recipe and your provider takes audio, the video: only its audio is taken out, and the video is deleted as soon as that is done. For a YouTube video it downloads its public page (or, when that is not possible, its basic data from YouTube: title, channel and thumbnail), its thumbnail and, if the description links to the author's website, that page; the video itself is not downloaded. If you follow YouTube channels, Instagram profiles or recipe websites in **Favourites**, when you open Favourites or one of them (at most once an hour, or when you tap Refresh) the app downloads their public page, their latest posts (the channel's public feed; the profile's version for embedding in websites; the website's feed and, if it uses WordPress, its public API, also for "More recipes" and for searching it) and their thumbnails. What you type to search a website is sent only to that website. What you follow and save stays on your phone.
6. **Reports and contact.** If you report AI-generated content or a problem, the app opens your email app with the message to miga@calamares.org already written; you decide whether to send it.

## Crash reports

If the app closes unexpectedly, a text report (app version, device model, Android version and error trace) is saved **only on your device**. When you open the app again you can view it, share it yourself or discard it. Nothing is sent automatically and services such as Crashlytics or Sentry are not used.

## Export and sharing

Exporting (JSON, ZIP, PDF), sharing recipes or lists and backups use the standard Android picker. You choose the destination; Miga does not send those files on its own.

If you protect a backup with a password, it is encrypted on your device with AES-256-GCM and a key derived from the password (PBKDF2). The password is neither stored nor sent anywhere; without it nobody, the developer included, can open the backup.

Sharing a book or a recipe as a file ("Share book", "Share recipe") leaves out your favourites, ratings and journal notes. It does include the name you set in Settings → Your name (or type when sharing), so whoever receives it sees "Shared by …"; you can share without a name.

With "Share link", the book or recipe (with that name) is encrypted on your device (AES-256-GCM) with a random key and uploaded encrypted to miga-share.calamares.org, where it is kept for 7 days and then deleted automatically. The key is only in the link itself, after the # sign, which browsers never send to the server: neither the server nor the developer can read the book, only whoever has the whole link. To limit the number of links per day, the server keeps an encrypted fingerprint of the date and the IP address that is deleted every day.

## On iPhone and iPad

The app for iPhone and iPad handles the same data and makes the same connections. What depends on the system changes:

- **Dictation**: recognition is done by Apple's speech service. When the language allows it, it happens on the device itself; otherwise the audio is sent to Apple to be turned into text. Miga receives the text, does not store the audio and asks your permission for the microphone and for speech recognition.
- **Camera**: barcodes and QR codes are read on the device; the image is neither stored nor sent.
- **Face ID or Touch ID**: if you turn on the lock, verification is done by the system. Miga only receives a "yes" or a "no".
- **API keys**: they are encrypted with a key kept in the device's keychain.
- **Notifications**: only those of the cooking mode timers.
- **System backups**: the iCloud backup, or the one you make on a computer, may include the app's data, as with any other app. Miga has no access to that backup.
- **Automatic backup and sync**: you choose the backup folder in Files. The system decides when it lets the app work in the background; Miga then makes the backup or syncs with your server, or does so when you open it.
- **Crash reports**: Miga keeps no report of its own. Diagnostic data is handled by the system according to your settings.

## Retention and deletion

Data is kept while the app is installed. You can:

- delete recipes, books, lists and templates in the app;
- remove your AI keys in Settings;
- delete sync connections (data already on your server is up to you as its administrator);
- delete everything by uninstalling the app or clearing its data in Android settings.

## Children

Miga is not aimed at children under 13 and collects no data that reveals the age of the person using it.

## Changes to this policy

Changes are published in this same document, together with the date of the update. The current version is always the one shipped with the app, in Settings → About → Privacy policy.

## Contact

For privacy questions write to **miga@calamares.org** (also from Settings → Help and support → Report a problem).
