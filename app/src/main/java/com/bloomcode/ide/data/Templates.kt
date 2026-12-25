package com.bloomcode.ide.data

/** Starter projects. Every template states plainly whether BloomCode can run it. */
class Template(val id: String, val title: String, val description: String, val runnable: Boolean, val files: Map<String, String>)

object Templates {
    private val botIndex = """
// The token comes from the DISCORD_TOKEN environment variable. Never paste it into this file.
// In the terminal, create a .env file in this project's folder (/app) with a line  DISCORD_TOKEN=your-token
// or run:  export DISCORD_TOKEN=your-token
try { require('dotenv').config(); } catch (e) { /* dotenv is optional; plain environment variables work too */ }
const { Client, Events, GatewayIntentBits } = require('discord.js');

const token = process.env.DISCORD_TOKEN;
if (!token) {
  console.error('DISCORD_TOKEN is not set. In the terminal, add it to a .env file in this project folder or run: export DISCORD_TOKEN=your-token');
  process.exit(1);
}

const client = new Client({ intents: [GatewayIntentBits.Guilds] });

client.once(Events.ClientReady, (c) => {
  console.log(`Ready! Logged in as ${'$'}{c.user.tag}`);
});

client.on(Events.InteractionCreate, async (interaction) => {
  if (!interaction.isChatInputCommand()) return;
  if (interaction.commandName === 'ping') {
    await interaction.reply(`Pong! ${'$'}{client.ws.ping}ms`);
  }
});

client.on(Events.Error, (err) => console.error('Client error:', err));
process.on('unhandledRejection', (err) => console.error('Unhandled rejection:', err));

client.login(token);
""".trimStart()

    private val christmasCard = """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Merry Christmas</title>
<style>
  html, body { margin: 0; height: 100%; background: #0d1b2a; color: #fff; font-family: sans-serif; }
  canvas { position: fixed; inset: 0; width: 100%; height: 100%; }
  main { position: relative; height: 100%; display: flex; flex-direction: column; align-items: center; justify-content: center; text-align: center; padding: 0 24px; box-sizing: border-box; }
  h1 { color: #ff6b6b; font-size: 2.4rem; margin: 12px 0; }
  .tree { font-size: 6rem; }
</style>
</head>
<body>
<canvas id="snow"></canvas>
<main>
  <div class="tree">&#127876;</div>
  <h1>Merry Christmas!</h1>
  <!-- Change these words to your own. -->
  <p>Wishing you a warm and happy holiday.</p>
  <p>From: your name</p>
</main>
<script>
  var c = document.getElementById('snow'), g = c.getContext('2d'), flakes = [];
  function size() { c.width = innerWidth; c.height = innerHeight; }
  addEventListener('resize', size); size();
  for (var i = 0; i < 90; i++) flakes.push({ x: Math.random(), y: Math.random(), r: 1 + Math.random() * 3 });
  function draw() {
    g.clearRect(0, 0, c.width, c.height);
    g.fillStyle = 'rgba(255,255,255,0.8)';
    flakes.forEach(function (f) {
      f.y = (f.y + f.r / 2000) % 1;
      g.beginPath(); g.arc(f.x * c.width, f.y * c.height, f.r, 0, 7); g.fill();
    });
    requestAnimationFrame(draw);
  }
  draw();
</script>
</body>
</html>
""".trimStart()

    private val botDeploy = """
// Registers slash commands. Run once after editing the command list:  node deploy-commands.js
// Needs DISCORD_TOKEN and CLIENT_ID (in the .env file or exported). Set GUILD_ID to register in one server instantly.
try { require('dotenv').config(); } catch (e) { /* dotenv is optional */ }
const { REST, Routes, SlashCommandBuilder } = require('discord.js');

const { DISCORD_TOKEN, CLIENT_ID, GUILD_ID } = process.env;
if (!DISCORD_TOKEN || !CLIENT_ID) {
  console.error('Set DISCORD_TOKEN and CLIENT_ID first: add them to a .env file in this project folder, or export them.');
  process.exit(1);
}

const commands = [
  new SlashCommandBuilder().setName('ping').setDescription('Replies with Pong!').toJSON(),
];

const rest = new REST({ version: '10' }).setToken(DISCORD_TOKEN);
const route = GUILD_ID ? Routes.applicationGuildCommands(CLIENT_ID, GUILD_ID) : Routes.applicationCommands(CLIENT_ID);

rest.put(route, { body: commands })
  .then((data) => console.log(`Registered ${'$'}{data.length} command(s).`))
  .catch((err) => { console.error(err); process.exit(1); });
""".trimStart()

    val all: List<Template> = listOf(
        Template("discordbot", "Discord.js bot", "discord.js v14 slash-command bot starter files.", true, mapOf(
            "package.json" to """{
  "name": "discord-bot",
  "version": "1.0.0",
  "private": true,
  "main": "index.js",
  "scripts": {
    "start": "node index.js",
    "deploy": "node deploy-commands.js"
  },
  "dependencies": {
    "discord.js": "^14.16.3",
    "dotenv": "^16.4.5"
  }
}
""",
            "index.js" to botIndex,
            "deploy-commands.js" to botDeploy,
            ".gitignore" to "node_modules/\n.env\n",
            "README.md" to "# Discord bot\n\n1. Terminal: set up Linux once, then run `npm install`.\n2. Create a `.env` file with `DISCORD_TOKEN=your-token` (and `CLIENT_ID=...`).\n3. Run `node index.js`, or press Start in the Bots tab.\n",
        )),
        Template("node", "Node.js", "Plain Node.js project with npm.", true, mapOf(
            "package.json" to "{\n  \"name\": \"node-app\",\n  \"version\": \"1.0.0\",\n  \"private\": true,\n  \"main\": \"index.js\",\n  \"scripts\": {\n    \"start\": \"node index.js\"\n  }\n}\n",
            "index.js" to "console.log('Hello from Node.js', process.version);\n",
            ".gitignore" to "node_modules/\n.env\n",
        )),
        Template("web", "Web page", "HTML, CSS and JavaScript with live preview.", true, mapOf(
            "index.html" to "<!DOCTYPE html>\n<html lang=\"en\">\n<head>\n  <meta charset=\"UTF-8\">\n  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n  <title>My page</title>\n  <link rel=\"stylesheet\" href=\"style.css\">\n</head>\n<body>\n  <h1>Hello</h1>\n  <button id=\"btn\">Click me</button>\n  <script src=\"script.js\"></script>\n</body>\n</html>\n",
            "style.css" to "body {\n  font-family: system-ui, sans-serif;\n  margin: 2rem;\n}\n\nbutton {\n  padding: 0.6rem 1rem;\n  border-radius: 999px;\n}\n",
            "script.js" to "document.getElementById('btn').addEventListener('click', () => {\n  alert('Hello from JavaScript');\n});\n",
        )),
        Template("typescript", "TypeScript", "Editing only. Install typescript with npm and compile with npx tsc in the terminal.", false, mapOf(
            "index.ts" to "const greet = (name: string): string => `Hello, \${name}`;\nconsole.log(greet('world'));\n",
            "tsconfig.json" to "{\n  \"compilerOptions\": {\n    \"target\": \"ES2022\",\n    \"module\": \"commonjs\",\n    \"outDir\": \"dist\",\n    \"strict\": true\n  }\n}\n",
            "package.json" to "{\n  \"name\": \"ts-app\",\n  \"version\": \"1.0.0\",\n  \"private\": true\n}\n",
        )),
        Template("python", "Python", "Runs with Python in the terminal.", false, mapOf("main.py" to "def main():\n    print('Hello, world')\n\n\nif __name__ == '__main__':\n    main()\n")),
        Template("java", "Java", "Editing only: no JDK is bundled.", false, mapOf("Main.java" to "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello, world\");\n    }\n}\n")),
        Template("c", "C", "Editing only: no compiler is bundled.", false, mapOf("main.c" to "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello, world\\n\");\n    return 0;\n}\n")),
        Template("cpp", "C++", "Editing only: no compiler is bundled.", false, mapOf("main.cpp" to "#include <iostream>\n\nint main() {\n    std::cout << \"Hello, world\" << std::endl;\n    return 0;\n}\n")),
        Template("kotlin", "Kotlin", "Editing only: no Kotlin compiler is bundled.", false, mapOf("main.kt" to "fun main() {\n    println(\"Hello, world\")\n}\n")),
        Template("christmas", "Christmas card", "An animated greeting page with falling snow. Edit the words and run it.", true, mapOf("index.html" to christmasCard)),
        Template("blank", "Blank", "An empty project.", true, mapOf("README.md" to "# New project\n")),
    )

    fun byId(id: String) = all.firstOrNull { it.id == id } ?: all.last()
}
