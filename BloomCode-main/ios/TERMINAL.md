# iOS Terminal

The Terminal tab is a project-scoped console. Select a project in Projects before using it.

## Examples

```text
pwd
ls
tree
cd src
ls
cat index.js
grep "TODO" index.js
node index.js
cd ..
touch notes.txt
mkdir assets
mv notes.txt assets/notes.txt
cp assets/notes.txt assets/notes-copy.txt
rm assets/notes-copy.txt
```

Paths may be relative to the current directory or project-root-relative when beginning with `/`.
The console blocks paths outside the active project.

## JavaScript runtime

`node file.js` is a compatibility convenience for plain JavaScript evaluation in JavaScriptCore.
It is not Node.js. There is no `require`, `process`, `fs`, npm, native addon support, Discord.js,
network package manager, or persistent process. HTML files should be opened with the editor's Preview action.

## Why this is not a full shell

iOS third-party apps are sandboxed and cannot provide the same Termux integration as Android. The terminal
therefore implements a finite set of file and text commands directly against the active project. It does
not pass user input to a shell or spawn arbitrary executable commands.
