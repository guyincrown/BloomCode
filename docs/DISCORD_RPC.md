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
"Idle" starts after 1 minute without any activity. Activity is any IDE event (typing, saving, opening) or any touch on the
screen, so reading code or scrolling a log is not idle. Updates are debounced (edits 2.5 s, minimum 4 s between sends), deduplicated, cleared 60 s after the app goes to the
background (unless a job or bot is running), and retried with backoff. Failures never crash the app.

### Hub pages (GitHub management)
Every Hub page has its own line, and the state line is the GitHub repo that page works on (name only, no owner):

| Hub page | Details line | Small icon |
|---|---|---|
| Profile | Managing a profile | profile (GitHub avatar) |
| GitHub | Managing a GitHub account | `act_git` |
| Repos | Browsing GitHub repositories / Managing a GitHub repository | `act_git` |
| Actions | Watching GitHub Actions | `act_build` |
| Pages | Managing GitHub Pages | `act_git` |
| Releases | Managing releases | `act_git` |
| Secrets | Managing repository secrets | `act_git` |
| Search | Searching GitHub code | `act_search` |
| Bot / Server / Hub settings | Managing a Discord bot / Managing a server / Adjusting Hub settings | `act_bot` / `act_terminal` / none |

Actions on GitHub show a short line for 8 seconds: committed, opened a pull request, re-running failed jobs, cancelled a run,
enabled/disabled Pages, created a release, updated/removed a secret, searching code, signed in/out. Secret names, commit
messages, search terms and your GitHub login are never sent. Repo names are hidden for private repos (and while a repo's
visibility is not known yet). Hub pages follow the **Git & GitHub** switch; the Bot page follows the **Bot** switch.

### BotForge portal

While the BotForge portal is open, the activity is still BloomCode. The state line is `Inside BotForge` (followed by the bot project name when
project names are shown), the details line says what is being edited (command, event, design, Studio), and the small image is `botforge_logo`,
loaded from the BloomCodeassets repository (`act_*.png`, one per page: workflow, command, event, embed, components, export, host, overlay, ai, settings, variables, webhook). With `RPC_ASSET_BASE_URL=keys`, upload an art asset named `botforge_logo`
instead. Command and event names follow the "file names" privacy setting; the bot category follows the "bot" setting.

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

BloomCode adds two standard activity buttons: **Website** (`https://bloomcodeapp.vercel.app/`) and **Discord** (`https://discord.gg/a5MYaZCCdk`).

## Images used (loaded from github.com/guyincrown/BloomCodeassets, nothing to upload)
By default BloomCode sends the raw GitHub URL of each image, so no Developer Portal upload is needed. Verified present in the repo:

| Key | File in the assets repo | Shown when |
|---|---|---|
| `bloomcode_logo` | `IMG_20261211_193218.jpg` | large image, always |
| `lang_html/typescript/javascript/python/java/cpp/c/kotlin` | `5968267.png`, `images (16).png`, `(18)`, `(19)`, `(20)`, `(21)`, `(40).jpeg`, `(41).jpeg` | editing that language |
| `lang_css`, `lang_json`, `lang_markdown` | `lang_css.png`, `lang_json.png`, `lang_markdown.png` | editing CSS / JSON / Markdown |
| `lang_php`, `lang_go`, `lang_rust`, `lang_sql`, `lang_shell`, `lang_yaml` | `lang_*.png` | editing `.php .go .rs .sql .sh/.bash .yaml/.yml` (recognised by extension only; the file name is never sent) |
| `act_editing` | `act_editing.png` | editing a file in a language without its own icon |
| `act_terminal`, `act_termux`, `act_git`, `act_build`, `act_bot`, `act_search` | `act_*.png` | terminal / Termux run / Git / build / bot / search activity |
| `act_idle` | `act_idle.png` | idle: no typing and no touch on the screen for 1 minute |

Language icons win over activity icons while you edit. Private mode and hidden categories show no small image.
The activity text (details and state) links to https://github.com/guyincrown/BloomCode/releases/ ; the existing Website button is kept.
This uses `Activity::SetDetailsUrl/SetStateUrl`, which exist in the bundled `discordpp.h`, but Discord's client decides how to display them: not verified on a device.

## Background and closing

When you leave BloomCode for another app, the current activity stays for 1 minute and then switches to "Idle". When you close BloomCode completely (swipe it away from recents), the presence is removed.

## BotForge presence (inside the BotForge portal)

The Discord application, and so the activity name, stays **BloomCode**. While the BotForge portal is open the presence content is BotForge's:
large image = BotForge logo, small image = a BotForge icon, details/state describe what is being edited. Images load from
`github.com/guyincrown/BloomCodeassets` (branch `main`, repo root). Upload these files there with exactly these names:

| File | Used for |
| --- | --- |
| `IMG_20261218_234849.jpg` | Large image (BotForge logo) |
| `act_bots.png` | Browsing projects / home |
| `act_workflow.png` | Project page |
| `act_command.png` | Editing a command |
| `act_event.png` | Editing an event |
| `act_embed.png` | Studio |
| `act_components.png` | Designing a message |
| `act_export.png` | Exporting a project |
| `act_host.png` | Hosting a bot |
| `act_idle.png` | Idle inside BotForge |
| `forge_lang_py.png` | Python (replaces the old Python icon everywhere, app and presence) |

`act_ai`, `act_overlay`, `act_settings`, `act_variables`, `act_webhook` are spare icons for future use. Private mode falls back to the plain BloomCode line.

## BotForge pages and small images

The small image follows the page: Project `act_workflow`, Command `act_command`, Event `act_event`, Studio `act_embed`, Components v2 `act_components`,
Exporting and Deploy `act_export`, Hosting `act_host`, Live `act_overlay`, Kits `act_ai`, Settings `act_settings`. Only a harmless descriptor
such as "5 steps" is sent as detail; private mode sends nothing specific.

**Layout in BotForge:** large image is always the BloomCode logo. First line is always "Inside BotForge". Second line says what you are doing
(plus project and a short descriptor when shown). The small image is the project's language (TypeScript, JavaScript or Python), or the page icon
on pages without a project.
