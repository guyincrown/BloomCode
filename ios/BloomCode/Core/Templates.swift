import Foundation

struct Template: Identifiable {
    let id: String
    let title: String
    let note: String
    let files: [String: String]
}

enum Templates {
    private static let botIndex = #"""
// Put your bot token in the DISCORD_TOKEN environment variable. Never paste it into this file.
const { Client, Events, GatewayIntentBits } = require('discord.js');

const token = process.env.DISCORD_TOKEN;
if (!token) {
  console.error('DISCORD_TOKEN is not set.');
  process.exit(1);
}

const client = new Client({ intents: [GatewayIntentBits.Guilds] });

client.once(Events.ClientReady, (c) => {
  console.log(`Ready! Logged in as ${c.user.tag}`);
});

client.on(Events.InteractionCreate, async (interaction) => {
  if (!interaction.isChatInputCommand()) return;
  if (interaction.commandName === 'ping') {
    await interaction.reply(`Pong! ${client.ws.ping}ms`);
  }
});

client.login(token);
"""#

    static let all: [Template] = [
        Template(id: "web", title: "Web page", note: "HTML, CSS and JavaScript with live preview.", files: [
            "index.html": #"""
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8">
  <meta name="viewport" content="width=device-width, initial-scale=1.0">
  <title>My page</title>
  <link rel="stylesheet" href="style.css">
</head>
<body>
  <h1>Hello</h1>
  <button id="btn">Click me</button>
  <script src="script.js"></script>
</body>
</html>

"""#,
            "style.css": "body {\n  font-family: system-ui, sans-serif;\n  margin: 2rem;\n}\n\nbutton {\n  padding: 0.6rem 1rem;\n  border-radius: 999px;\n}\n",
            "script.js": "document.getElementById('btn').addEventListener('click', () => {\n  document.querySelector('h1').textContent = 'Clicked!';\n});\n",
        ]),
        Template(id: "javascript", title: "JavaScript", note: "Runs inside the app with JavaScriptCore (console.log works; no Node.js APIs).", files: [
            "main.js": "const greet = (name) => `Hello, ${name}`;\nconsole.log(greet('world'));\nconsole.log([1, 2, 3].map((n) => n * 2));\n",
        ]),
        Template(id: "node", title: "Node.js", note: "Editing only on iPhone: iOS cannot run Node.js. Push to GitHub and run it elsewhere.", files: [
            "package.json": "{\n  \"name\": \"node-app\",\n  \"version\": \"1.0.0\",\n  \"private\": true,\n  \"main\": \"index.js\",\n  \"scripts\": {\n    \"start\": \"node index.js\"\n  }\n}\n",
            "index.js": "console.log('Hello from Node.js', process.version);\n",
            ".gitignore": "node_modules/\n.env\n",
        ]),
        Template(id: "discordbot", title: "Discord.js bot", note: "Editing only on iPhone. Run it on a server or on your Android phone.", files: [
            "package.json": "{\n  \"name\": \"discord-bot\",\n  \"version\": \"1.0.0\",\n  \"private\": true,\n  \"main\": \"index.js\",\n  \"scripts\": {\n    \"start\": \"node index.js\"\n  },\n  \"dependencies\": {\n    \"discord.js\": \"^14.16.3\"\n  }\n}\n",
            "index.js": botIndex,
            ".gitignore": "node_modules/\n.env\n",
        ]),
        Template(id: "typescript", title: "TypeScript", note: "Editing only.", files: [
            "index.ts": "const greet = (name: string): string => `Hello, ${name}`;\nconsole.log(greet('world'));\n",
            "tsconfig.json": "{\n  \"compilerOptions\": {\n    \"target\": \"ES2022\",\n    \"module\": \"commonjs\",\n    \"outDir\": \"dist\",\n    \"strict\": true\n  }\n}\n",
        ]),
        Template(id: "python", title: "Python", note: "Editing only.", files: [
            "main.py": "def main():\n    print('Hello, world')\n\n\nif __name__ == '__main__':\n    main()\n",
        ]),
        Template(id: "java", title: "Java", note: "Editing only.", files: [
            "Main.java": "public class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello, world\");\n    }\n}\n",
        ]),
        Template(id: "c", title: "C", note: "Editing only.", files: [
            "main.c": "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello, world\\n\");\n    return 0;\n}\n",
        ]),
        Template(id: "cpp", title: "C++", note: "Editing only.", files: [
            "main.cpp": "#include <iostream>\n\nint main() {\n    std::cout << \"Hello, world\" << std::endl;\n    return 0;\n}\n",
        ]),
        Template(id: "kotlin", title: "Kotlin", note: "Editing only.", files: [
            "main.kt": "fun main() {\n    println(\"Hello, world\")\n}\n",
        ]),
        Template(id: "blank", title: "Blank", note: "An empty project.", files: [
            "README.md": "# New project\n",
        ]),
    ]
}
