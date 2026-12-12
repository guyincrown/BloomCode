# Discord Rich Presence setup

BloomCode uses the Discord Social SDK (`app/libs/discord_partner_sdk.aar`) with `UpdateRichPresence`. The shipped code path
(JNI in `app/src/main/cpp/discord_bridge.cpp`) follows the SDK header `discordpp.h` and has **not been run against a Discord client**.

## 1. Create your Discord application
1. https://discord.com/developers/applications → **New Application** → name it `BloomCode`.
2. Copy the **Application ID**. Build with it: `DISCORD_APPLICATION_ID=<id> ./gradlew assembleDebug`
   (or `DISCORD_APPLICATION_ID=<id>` in `gradle.properties`, or the GitHub Actions repository variable of that name).
3. The Discord mobile app must be installed on the phone; presence is shown on the user's profile.
   (The Social SDK may require the application to be enabled for it in the Developer Portal; check Discord's current docs.)

## 2. Upload the Rich Presence art (Developer Portal → Rich Presence → Art Assets)
Do **not** use raw GitHub URLs. Upload each image from https://github.com/guyincrown/BloomCodeassets under **exactly** this key (lowercase):

| Asset key | Source file in the assets repo | Used for |
|---|---|---|
| `bloomcode_logo` | `IMG_20261211_193218.jpg` (BloomCode logo) | large image, always |
| `lang_html` | `5968267.png` | HTML |
| `lang_typescript` | `images (16).png` | TypeScript |
| `lang_javascript` | `images (18).png` | JavaScript |
| `lang_python` | `images (19).png` | Python |
| `lang_java` | `images (20).png` | Java |
| `lang_cpp` | `images (21).png` | C++ |
| `lang_c` | `images (40).jpeg` | C |
| `lang_kotlin` | `images (41).jpeg` | Kotlin |

The file-to-language mapping comes from your list; the images themselves were **not inspected** by the author (no network),
so confirm each picture matches its key. CSS, JSON, Markdown and non-code activity have no small image: only the large logo
is shown. Use square images (Discord recommends at least 1024×1024 for the large asset; verify current guidance in the portal).
New assets can take a few minutes to appear.

## 3. What is shown
Details/state lines describe what you do ("Editing index.js", "Installing dependencies", "Running a Discord.js bot",
"Committing changes", "Pushing to GitHub"…), with the project name, language icon and elapsed time where permitted.
Updates are debounced (edits 2.5 s, minimum 4 s between sends), deduplicated, cleared 60 s after the app goes to the
background (unless a job or bot is running), and retried with backoff. Failures never crash the app.

## 4. Privacy (enforced in one place: `PresenceComposer`)
Settings → Rich Presence: enable/disable, private mode (generic text), hide project, file names, language, elapsed time, and
per-category sharing (editing, terminal, bot, Git, builds). Command text, env values, tokens and sensitive files (`.env*`,
`*.pem`, `*.key`…) are never shown. Changing a setting re-composes the current activity immediately.

## Images not showing?
1. Keys must match exactly (lowercase) and be uploaded under the **same application** whose ID the app was built with.
2. Wait a few minutes after uploading; then toggle Rich Presence off/on in Settings.
3. By default images load from `raw.githubusercontent.com/guyincrown/BloomCodeassets/main/` (repo must be public, branch `main`).
   Build with `RPC_ASSET_BASE_URL=keys` to use Portal asset keys instead. Another option: host square PNGs named `<key>.png` (e.g. `bloomcode_logo.png`, `lang_kotlin.png`) at a
   public https folder and build with `RPC_ASSET_BASE_URL=https://your.host/folder` (env var or `gradle.properties`).


## Rich Presence buttons

BloomCode adds two standard activity buttons: **Website** (`https://guyincrown.github.io/BloomCode/`) and **Discord** (`https://discord.gg/a5MYaZCCdk`).
