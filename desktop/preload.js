'use strict';
const { contextBridge, ipcRenderer } = require('electron');
const call = async (name, ...args) => {
  const r = await ipcRenderer.invoke(name, ...args);
  if (!r.ok) throw new Error(r.error);
  return r.value;
};
const on = (ch, cb) => { const f = (_e, d) => cb(d); ipcRenderer.on(ch, f); return () => ipcRenderer.removeListener(ch, f); };
contextBridge.exposeInMainWorld('bloom', {
  call,
  termRun: (id, cmd, cwd, env) => ipcRenderer.send('term:run', id, cmd, cwd, env),
  termStdin: (id, t) => ipcRenderer.send('term:stdin', id, t),
  termKill: (id) => ipcRenderer.send('term:kill', id),
  onTerm: (cb) => on('term:event', cb),
  onRpcStatus: (cb) => on('rpc:status', cb),
  onGitProgress: (cb) => on('git:progress', cb),
});
