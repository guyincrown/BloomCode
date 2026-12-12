# Runtime notes
* **Node.js**: nodejs-mobile (`libnode.so`, Node 18) hosted in separate Android processes `:node0…:node3` (Node can only be started once per process). Output is piped back through a Messenger IPC. Stop = kill that process.
* **npm**: bundled as `assets/runtime/npm.zip`, unpacked to `filesDir/runtime/npm` on first use. Cache, prefix and config live in app storage. Registry configurable in Settings. Install scripts are disabled unless enabled in Settings.
* **Shell**: non-node commands use `/system/bin/sh -c` (toybox). Many Linux tools (git, python, gcc) do not exist on Android; use the Git tab for Git.
* **Android 11+**: `os.networkInterfaces`, `os.cpus` and `os.userInfo` are wrapped by `assets/runtime/prelude.js` so discord.js and npm do not crash.
* Not verified on a device: the whole Node path. If `libnode.so` is absent the app reports "not bundled".
