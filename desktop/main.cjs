const { app, BrowserWindow, WebContentsView, ipcMain, session, shell, dialog } = require("electron");
const path = require("node:path");
const fs = require("node:fs");

let win;
let view;
let tabs = [];
let voiceEnabled = true;
let voiceLanguage = "en-US";
let aiEnabled = true;
let aiProviderIndex = 0;
const AI_PROVIDERS = [
  { name: "Google Gemini", url: "https://gemini.google.com" },
  { name: "ChatGPT", url: "https://chatgpt.com" },
  { name: "Microsoft Copilot", url: "https://copilot.microsoft.com" },
  { name: "Perplexity", url: "https://www.perplexity.ai" }
];
const startupUrl = process.argv.find((arg) => arg.startsWith("--osei-open-url="))?.slice("--osei-open-url=".length);
const TOOLBAR_HEIGHT = 82;
const HOME = "https://www.google.com";

function safeHttpUrl(value) {
  const input = String(value || "").trim();
  if (!input) return HOME;
  try {
    const candidate = new URL(/^[a-zA-Z][a-zA-Z\d+.-]*:\/\//.test(input) ? input : "https://" + input);
    if (candidate.protocol === "http:" || candidate.protocol === "https:") return candidate.href;
  } catch (_) {}
  return "https://www.google.com/search?q=" + encodeURIComponent(input);
}

function sendState() {
  if (!win || !view || win.isDestroyed()) return;
  win.webContents.send("browser:state", {
    url: view.webContents.getURL(),
    title: view.webContents.getTitle(),
    loading: view.webContents.isLoading(),
    canGoBack: view.webContents.canGoBack(),
    canGoForward: view.webContents.canGoForward()
  });
}

function layout() {
  if (!win || !view) return;
  const [width, height] = win.getContentSize();
  for (const tab of tabs) tab.setBounds(tab === view ? { x: 0, y: TOOLBAR_HEIGHT, width, height: Math.max(0, height - TOOLBAR_HEIGHT) } : { x: 0, y: TOOLBAR_HEIGHT, width: 0, height: 0 });
}

function createTab(url = HOME) {
  const tab = new WebContentsView({ webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true } });
  tabs.push(tab); win.contentView.addChildView(tab);
  tab.webContents.setWindowOpenHandler(({ url: target }) => ({ action: /^https?:\/\//i.test(target) ? "allow" : "deny", overrideBrowserWindowOptions: { parent: win, width: 520, height: 720, autoHideMenuBar: true, webPreferences: { contextIsolation: true, nodeIntegration: false, sandbox: true } } }));
  tab.webContents.on("did-create-window", (popup) => { popup.setMenuBarVisibility(false); popup.on("closed", () => { if (win && !win.isDestroyed()) win.focus(); }); });
  tab.webContents.on("will-navigate", (event, target) => { try { if (!["http:", "https:"].includes(new URL(target).protocol)) event.preventDefault(); } catch (_) { event.preventDefault(); } });
  for (const name of ["did-navigate", "did-navigate-in-page", "did-finish-load", "did-stop-loading", "page-title-updated"]) tab.webContents.on(name, () => { if (tab === view) sendState(); });
  tab.webContents.on("did-fail-load", (_event, code, description, failedUrl, isMainFrame) => { if (tab === view && isMainFrame && win && !win.isDestroyed()) win.webContents.send("browser:error", { code, description, url: failedUrl }); });
  view = tab; layout(); tab.webContents.loadURL(safeHttpUrl(url)).catch(() => {}); sendState(); return tab;
}

function activateTab(index) { if (!win || index < 0 || index >= tabs.length) return; view = tabs[index]; layout(); sendState(); }

async function showTabs() {
  if (!win || !tabs.length) return;
  const labels = tabs.map((tab, i) => (tab === view ? "✓ " : "") + (i + 1) + ". " + (tab.webContents.getTitle() || tab.webContents.getURL() || "New tab").slice(0, 55));
  const result = await dialog.showMessageBox(win, { type: "info", title: "Osei Browser tabs", message: "Open tabs: " + tabs.length, buttons: ["＋ New tab", "Close current tab", ...labels, "Done"], cancelId: labels.length + 2, noLink: true });
  if (result.response === 0) createTab(HOME);
  else if (result.response === 1) { if (tabs.length === 1) view.webContents.loadURL(HOME).catch(() => {}); else { const closing = view; const i = tabs.indexOf(closing); tabs.splice(i, 1); win.contentView.removeChildView(closing); closing.webContents.close(); activateTab(Math.max(0, i - 1)); } }
  else if (result.response >= 2 && result.response < labels.length + 2) activateTab(result.response - 2);
}

function createWindow() {
  win = new BrowserWindow({
    width: 1320,
    height: 860,
    minWidth: 820,
    minHeight: 560,
    title: "Osei Browser",
    backgroundColor: "#0b1730",
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.cjs"),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  });

  createTab(startupUrl ? safeHttpUrl(startupUrl) : HOME);

  win.on("resize", layout);
  win.loadFile(path.join(__dirname, "index.html")).catch(console.error);
  win.on("closed", () => { win = null; view = null; tabs = []; });
}

ipcMain.handle("browser:tabs", () => showTabs());
ipcMain.handle("browser:new-tab", () => createTab(HOME));
ipcMain.handle("browser:navigate", async (_event, value) => {
  if (!view) return;
  const url = safeHttpUrl(value);
  await view.webContents.loadURL(url);
  return url;
});
ipcMain.handle("browser:back", () => { if (view?.webContents.canGoBack()) view.webContents.goBack(); });
ipcMain.handle("browser:forward", () => { if (view?.webContents.canGoForward()) view.webContents.goForward(); });
ipcMain.handle("browser:reload", () => view?.webContents.reload());
ipcMain.handle("browser:stop", () => view?.webContents.stop());
ipcMain.handle("browser:home", () => view?.webContents.loadURL(HOME));
ipcMain.handle("browser:state", () => ({
  url: view?.webContents.getURL() || "",
  title: view?.webContents.getTitle() || "",
  loading: view?.webContents.isLoading() || false,
  canGoBack: view?.webContents.canGoBack() || false,
  canGoForward: view?.webContents.canGoForward() || false
}));
ipcMain.handle("browser:open-external", async (_event, url) => {
  if (typeof url === "string" && /^https?:\/\//i.test(url)) await shell.openExternal(url);
});


ipcMain.handle("browser:settings", () => ({
  voiceEnabled,
  voiceLanguage,
  aiEnabled,
  aiProvider: AI_PROVIDERS[aiProviderIndex].name
}));
ipcMain.handle("browser:open-ai", async () => {
  if (!aiEnabled) {
    await dialog.showMessageBox(win, { type: "info", message: "AI assistant is turned off. Enable it in AI Settings." });
    return;
  }
  await view?.webContents.loadURL(AI_PROVIDERS[aiProviderIndex].url);
});
ipcMain.handle("browser:menu", async () => {
  if (!win || win.isDestroyed()) return;
  const choice = await dialog.showMessageBox(win, {
    type: "info",
    title: "Osei Browser",
    message: "Osei Browser settings and tools",
    detail: "Manage website shortcuts, voice, AI, privacy and help.",
    buttons: ["Install website / create desktop shortcut", "Clear browsing data", "Voice Settings", "AI Settings", "Help & support", "About Osei Browser", "Cancel"],
    cancelId: 6,
    noLink: true
  });
  if (choice.response === 0) {
    const url = safeHttpUrl(view?.webContents.getURL() || HOME);
    let title = view?.webContents.getTitle() || new URL(url).hostname;
    title = title.replace(/[\\/:*?"<>|]/g, "-").trim().slice(0, 70) || "Website";
    const shortcutPath = path.join(app.getPath("desktop"), title + " - Osei Browser.lnk");
    const created = shell.writeShortcutLink(shortcutPath, "create", {
      target: process.execPath,
      args: ["--osei-open-url=" + url],
      description: "Open " + title + " in Osei Browser"
    });
    await dialog.showMessageBox(win, created
      ? { type: "info", message: "Website shortcut created on your desktop." }
      : { type: "error", message: "Could not create the desktop shortcut." });
  } else if (choice.response === 1) {
    const confirm = await dialog.showMessageBox(win, {
      type: "warning",
      title: "Clear browsing data",
      message: "Clear cookies, cache and saved website data?",
      detail: "This may sign you out of websites. Bookmarks and desktop shortcuts are not affected.",
      buttons: ["Cancel", "Clear data"],
      defaultId: 1,
      cancelId: 0
    });
    if (confirm.response === 1) {
      await Promise.all([
        session.defaultSession.clearStorageData({
          storages: ["appcache", "cookies", "filesystem", "indexeddb", "localstorage", "shadercache", "websql", "serviceworkers", "cachestorage"]
        }),
        session.defaultSession.clearCache()
      ]);
      await dialog.showMessageBox(win, { type: "info", message: "Browsing data cleared." });
    }
  } else if (choice.response === 2) {
    const voice = await dialog.showMessageBox(win, {
      type: "info",
      title: "Voice Settings",
      message: "Voice search: " + (voiceEnabled ? "On" : "Off") + "\nLanguage: " + voiceLanguage,
      detail: "Turn voice search on or off, choose a language, or read the current page aloud.",
      buttons: [voiceEnabled ? "Turn voice search off" : "Turn voice search on", "English (US)", "English (UK)", "French", "Spanish", "Read current page aloud", "Done"],
      cancelId: 6
    });
    if (voice.response === 0) voiceEnabled = !voiceEnabled;
    else if (voice.response === 1) voiceLanguage = "en-US";
    else if (voice.response === 2) voiceLanguage = "en-GB";
    else if (voice.response === 3) voiceLanguage = "fr-FR";
    else if (voice.response === 4) voiceLanguage = "es-ES";
    else if (voice.response === 5 && view) {
      await view.webContents.executeJavaScript("(() => { const text = (document.body?.innerText || document.title || '').slice(0, 4000); if (text && 'speechSynthesis' in window) { speechSynthesis.cancel(); speechSynthesis.speak(new SpeechSynthesisUtterance(text)); } return !!text; })()");
    }
    win.webContents.send("browser:settings", { voiceEnabled, voiceLanguage, aiEnabled, aiProvider: AI_PROVIDERS[aiProviderIndex].name });
  } else if (choice.response === 3) {
    const ai = await dialog.showMessageBox(win, {
      type: "info",
      title: "AI Settings",
      message: "AI assistant: " + (aiEnabled ? "On" : "Off") + "\nSelected provider: " + AI_PROVIDERS[aiProviderIndex].name,
      detail: "Choose a web-based AI assistant. Osei Browser does not require a paid API key.",
      buttons: ["Google Gemini", "ChatGPT", "Microsoft Copilot", "Perplexity", aiEnabled ? "Disable AI" : "Enable AI", "Open selected AI", "Done"],
      cancelId: 6
    });
    if (ai.response >= 0 && ai.response <= 3) aiProviderIndex = ai.response;
    else if (ai.response === 4) aiEnabled = !aiEnabled;
    else if (ai.response === 5 && aiEnabled) await view?.webContents.loadURL(AI_PROVIDERS[aiProviderIndex].url);
    win.webContents.send("browser:settings", { voiceEnabled, voiceLanguage, aiEnabled, aiProvider: AI_PROVIDERS[aiProviderIndex].name });
  } else if (choice.response === 4) {
    await dialog.showMessageBox(win, {
      type: "info",
      title: "Osei Browser Help",
      message: "Search: type a phrase or website address in the address bar.\nBack, Forward, Reload and Home are beside the address bar.\nVoice: use the microphone button and enable Voice Search in Voice Settings.\nAI: choose an assistant in AI Settings, then use the AI button.\nInstall website: create a desktop shortcut from the menu.\nPrivacy: use Clear browsing data."
    });
  } else if (choice.response === 5) {
    await dialog.showMessageBox(win, {
      type: "info",
      title: "About Osei Browser",
      message: "Osei Browser\nVersion 0.1.0\nA Chromium-based browser by Osei AI."
    });
  }
});

app.whenReady().then(() => {
  session.defaultSession.setPermissionRequestHandler((_wc, permission, callback) => {
    callback(["media", "geolocation", "notifications"].includes(permission));
  });
  session.defaultSession.on("will-download", (_event, item) => {
    const downloadsDir = app.getPath("downloads");
    const originalName = item.getFilename() || "download";
    const safeName = originalName.replace(/[\\\\/:*?"<>|]/g, "_");
    let destination = path.join(downloadsDir, safeName);
    if (fs.existsSync(destination)) {
      const ext = path.extname(safeName);
      const base = path.basename(safeName, ext);
      let index = 1;
      while (fs.existsSync(destination)) {
        destination = path.join(downloadsDir, base + " (" + index++ + ")" + ext);
      }
    }
    item.setSavePath(destination);
    item.once("done", (_event, state) => {
      if (state === "completed" && win && !win.isDestroyed()) {
        win.webContents.send("browser:download-complete", { filename: path.basename(destination), path: destination });
      }
    });
  });
  createWindow();
  app.on("activate", () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});
app.on("window-all-closed", () => { if (process.platform !== "darwin") app.quit(); });
