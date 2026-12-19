import { app, BrowserWindow, dialog, ipcMain, Menu, shell } from 'electron';
import path from 'node:path';
import fs from 'node:fs/promises';
import { spawn } from 'node:child_process';
import AdmZip from 'adm-zip';
import Store from 'electron-store';
const RPC: any = require('discord-rpc');
const store = new Store({ name: 'bloomcode-desktop' });
const DISCORD_APP_ID = '1581243410042454161';
let rpcClient: any = null;
let rpcEnabled = false;
async function startRpc(){try{if(rpcClient)return;RPC.register(DISCORD_APP_ID);const client=new RPC.Client({transport:'ipc'});client.on('ready',()=>{rpcClient=client;void client.setActivity({details:'Coding in BloomCode',state:'Building something great',largeImageKey:'act_idle',largeImageText:'BloomCode IDE',instance:false})});await client.login({clientId:DISCORD_APP_ID});}catch{rpcClient=null}}
async function stopRpc(){rpcEnabled=false;if(rpcClient){try{await rpcClient.clearActivity();await rpcClient.destroy()}catch{}rpcClient=null}}

let win: BrowserWindow | null = null;
const isDev = !app.isPackaged;
function createWindow() {
  win = new BrowserWindow({ width: 1440, height: 900, minWidth: 980, minHeight: 640, backgroundColor: '#111113', title: 'BloomCode', autoHideMenuBar: true, frame: false,
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, nodeIntegration: false, sandbox: true } });
  if (isDev) win.loadURL('http://localhost:5173'); else win.loadFile(path.join(__dirname, '../renderer/index.html'));
  win.on('closed', () => { win = null; });
}
app.whenReady().then(() => { Menu.setApplicationMenu(null); createWindow(); app.on('activate', () => { if (!BrowserWindow.getAllWindows().length) createWindow(); }); });
app.on('window-all-closed', () => { if (process.platform !== 'darwin') app.quit(); });

ipcMain.handle('dialog:openFolder', async () => { const r = await dialog.showOpenDialog({ properties: ['openDirectory'] }); return r.canceled ? null : r.filePaths[0]; });
ipcMain.handle('dialog:openFiles', async () => { const r = await dialog.showOpenDialog({ properties: ['openFile', 'multiSelections'] }); return r.canceled ? [] : r.filePaths; });
ipcMain.handle('dialog:saveFileAs', async (_e, suggested?:string) => { const r=await dialog.showSaveDialog({defaultPath:suggested}); return r.canceled?null:r.filePath??null; });
ipcMain.handle('settings:get', () => store.get('settings', {}));
ipcMain.handle('settings:set', (_e, settings) => { store.set('settings', settings); return true; });
ipcMain.handle('settings:recent', () => store.get('recent', []));
ipcMain.handle('settings:addRecent', (_e, dir:string) => { const old=store.get('recent', []) as string[]; store.set('recent',[dir,...old.filter(x=>x!==dir)].slice(0,12)); });
ipcMain.handle('project:create', async (_e, name:string, template:string, parentDir?:string) => {
  const base = parentDir || app.getPath('documents');
  const safe = name.trim().replace(/[<>:"\/\\|?*]/g, '-') || 'New Project';
  let dir = path.join(base, safe), n = 1;
  while (true) { try { await fs.access(dir); dir = path.join(base, `${safe}-${++n}`); } catch { break; } }
  await fs.mkdir(dir, { recursive: true });
  const slug = safe.toLowerCase().replace(/[^a-z0-9-]/g, '-') || 'new-project';
  const templates:Record<string,Record<string,string>> = {
    empty: { 'README.md': [`# ${safe}`, '', 'Created with BloomCode.'].join('\n') },
    node: { 'package.json': JSON.stringify({name:slug,version:'1.0.0',private:true,scripts:{start:'node index.js'}},null,2), 'index.js': ['// Created with BloomCode','console.log("Hello from BloomCode!");'].join('\n'), '.gitignore': ['node_modules/','.env'].join('\n') },
    discord: { 'package.json': JSON.stringify({name:slug,version:'1.0.0',main:'index.js',scripts:{start:'node index.js'},dependencies:{'discord.js':'^14.16.3'}},null,2), 'index.js': ['const { Client, GatewayIntentBits } = require("discord.js");','const client = new Client({ intents: [GatewayIntentBits.Guilds] });','client.once("ready", () => console.log("Logged in as " + client.user.tag));','client.login(process.env.DISCORD_TOKEN);'].join('\n'), '.env.example': 'DISCORD_TOKEN=your_token_here', '.gitignore': ['node_modules/','.env'].join('\n') },
    web: { 'index.html': ['<!doctype html>','<html lang="en"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>'+safe+'</title><link rel="stylesheet" href="style.css"></head>','<body><main><h1>Hello, BloomCode.</h1><p>Your next project starts here.</p></main><script src="script.js"></script></body></html>'].join('\n'), 'style.css': ['*{box-sizing:border-box}','body{margin:0;min-height:100vh;display:grid;place-items:center;font-family:system-ui;background:#111113;color:#f5f5f7}main{text-align:center}'].join('\n'), 'script.js': 'console.log("BloomCode project ready");' },
    python: { 'main.py': ['def main():','    print("Hello from BloomCode!")','','if __name__ == "__main__":','    main()'].join('\n'), 'requirements.txt': '', '.gitignore': ['__pycache__/','.venv/','.env'].join('\n') },
    vite: { 'package.json': JSON.stringify({name:slug,version:'1.0.0',private:true,scripts:{dev:'vite',build:'vite build'},dependencies:{react:'^18.3.1','react-dom':'^18.3.1'},devDependencies:{vite:'^6.0.5',typescript:'^5.7.2'}},null,2), 'index.html': '<div id="root"></div><script type="module" src="/src/main.tsx"></script>', 'src/main.tsx': ['import React from "react";','import { createRoot } from "react-dom/client";','import "./style.css";','function App(){return <main><h1>BloomCode</h1><p>Build something great.</p></main>}','createRoot(document.getElementById("root")!).render(<App/>);'].join('\n'), 'src/style.css': 'body{font-family:system-ui;margin:0;background:#111;color:#fff}main{padding:4rem}' }
  };
  for (const [file, content] of Object.entries(templates[template] || templates.empty)) {
    const target = path.join(dir, file); await fs.mkdir(path.dirname(target), { recursive: true }); await fs.writeFile(target, content, 'utf8');
  }
  return dir;
});
ipcMain.handle('project:export', async (_e, dir:string) => {const r=await dialog.showSaveDialog({defaultPath:path.basename(dir)+'.zip',filters:[{name:'ZIP archive',extensions:['zip']}]});if(r.canceled||!r.filePath)return null;const zip=new AdmZip();const walk=async(folder:string,rel='')=>{for(const item of await fs.readdir(folder,{withFileTypes:true})){if(['node_modules','.git','.venv','dist','build'].includes(item.name))continue;const full=path.join(folder,item.name),sub=path.join(rel,item.name);if(item.isDirectory())await walk(full,sub);else if(!item.name.startsWith('.env')&&!/\.(pem|key|p12|jks)$/i.test(item.name))zip.addFile(sub,await fs.readFile(full));}};await walk(dir);zip.writeZip(r.filePath);return r.filePath;});
ipcMain.handle('project:import', async () => {const r=await dialog.showOpenDialog({properties:['openFile'],filters:[{name:'ZIP archive',extensions:['zip']}]});if(r.canceled||!r.filePaths[0])return null;const target=path.join(app.getPath('documents'),'BloomCode Projects',path.basename(r.filePaths[0],'.zip'));await fs.mkdir(target,{recursive:true});const zip=new AdmZip(r.filePaths[0]);for(const entry of zip.getEntries()){const out=path.resolve(target,entry.entryName);if(!out.startsWith(path.resolve(target)+path.sep))throw new Error('Unsafe archive path');if(entry.isDirectory)await fs.mkdir(out,{recursive:true});else{const base=path.basename(entry.entryName);if(base.toLowerCase().startsWith('.env')||/\.(pem|key|p12|jks)$/i.test(base))continue;await fs.mkdir(path.dirname(out),{recursive:true});await fs.writeFile(out,entry.getData())}}return target;});
ipcMain.handle('git:identity', async (_e,cwd:string) => {const run=(key:string)=>new Promise<string>(resolve=>{const p=spawn('git',['config','--get',key],{cwd,windowsHide:true});let o='';p.stdout.on('data',d=>o+=d);p.on('close',()=>resolve(o.trim()))});return {name:await run('user.name'),email:await run('user.email')}});
ipcMain.handle('github:request', async (_e,token:string,endpoint:string,method='GET',body?:any) => {if(!/^\/(user|user\/repos|repos\/|search\/)/.test(endpoint))throw new Error('GitHub endpoint not allowed');const response=await fetch('https://api.github.com'+endpoint,{method,headers:{Authorization:`Bearer ${token}`,Accept:'application/vnd.github+json','X-GitHub-Api-Version':'2022-11-28',...(body?{'Content-Type':'application/json'}:{})},body:body?JSON.stringify(body):undefined});const data=await response.json().catch(()=>({}));if(!response.ok)throw new Error(data.message||`GitHub API ${response.status}`);return data;});
ipcMain.handle('fs:readDir', async (_e, dir: string) => {
  const rows = await fs.readdir(dir, { withFileTypes: true });
  return Promise.all(rows.filter(x => x.name !== 'node_modules' && x.name !== '.git').map(async x => { const full = path.join(dir, x.name); const st = await fs.stat(full); return { name: x.name, path: full, isDirectory: x.isDirectory(), size: st.size }; }));
});
ipcMain.handle('fs:readFile', async (_e, file: string) => {const stat=await fs.stat(file);if(stat.size>2*1024*1024)throw new Error('Files larger than 2 MB are not opened in the editor.');const data=await fs.readFile(file);if(data.includes(0))throw new Error('Binary files cannot be opened in the editor.');return data.toString('utf8')});
ipcMain.handle('fs:writeFile', async (_e, file: string, content: string) => { await fs.mkdir(path.dirname(file), { recursive: true }); await fs.writeFile(file, content, 'utf8'); return true; });
ipcMain.handle('fs:createFile', async (_e, file: string) => { await fs.mkdir(path.dirname(file), { recursive: true }); await fs.writeFile(file, '', { flag: 'wx' }); return true; });
ipcMain.handle('fs:createFolder', async (_e, dir: string) => { await fs.mkdir(dir, { recursive: true }); return true; });
ipcMain.handle('fs:rename', async (_e, from: string, to: string) => { await fs.rename(from, to); return true; });
ipcMain.handle('fs:delete', async (_e, target: string) => { await fs.rm(target, { recursive: true, force: true }); return true; });
ipcMain.handle('shell:openPath', async (_e, target: string) => shell.openPath(target));
ipcMain.handle('shell:openExternal', async (_e, target: string) => {if(!/^https:\/\//i.test(target))throw new Error('Only HTTPS links can be opened externally');await shell.openExternal(target);return true});
ipcMain.handle('terminal:run', async (event, cwd: string, command: string) => new Promise<{code:number|null,output:string}>((resolve) => {
  const child = spawn('powershell.exe', ['-NoLogo', '-NoProfile', '-NonInteractive', '-Command', command], { cwd, windowsHide: true, env: process.env });
  let output = ''; const append = (s: string) => { const safe=s.replace(/(gh[pousr]_[A-Za-z0-9_]{20,}|github_pat_[A-Za-z0-9_]{20,}|[MN][A-Za-z0-9_-]{23,}\.[A-Za-z0-9_-]{6,}\.[A-Za-z0-9_-]{20,})/g,'[REDACTED TOKEN]').replace(/(\b(?:TOKEN|PASSWORD|SECRET|API_KEY)\s*=\s*)[^\r\n]+/gi,'$1[REDACTED]');output += safe; event.sender.send('terminal:data', safe); };
  child.stdout.on('data', d => append(d.toString())); child.stderr.on('data', d => append(d.toString()));
  child.on('close', code => resolve({ code, output })); child.on('error', e => { append(`${e.message}\r\n`); resolve({ code: -1, output }); });
}));
ipcMain.handle('rpc:set', async (_e, enabled:boolean, details?:string, state?:string) => {rpcEnabled=enabled;if(!enabled){await stopRpc();return false}await startRpc();if(rpcClient)await rpcClient.setActivity({details:details||'Coding in BloomCode',state:state||'Building something great',largeImageKey:'act_idle',largeImageText:'BloomCode IDE',instance:false});return !!rpcClient});
ipcMain.handle('window:minimize', () => win?.minimize());
ipcMain.handle('window:toggleMaximize', () => { if (!win) return; if (win.isMaximized()) win.unmaximize(); else win.maximize(); });
ipcMain.handle('window:close', () => win?.close());
ipcMain.handle('app:version', () => app.getVersion());
