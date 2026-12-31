const { app, BrowserWindow, WebContentsView, ipcMain, session, shell, dialog } = require("electron");
const path = require("node:path");

let win;
let view;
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
  view.setBounds({ x: 0, y: TOOLBAR_HEIGHT, width, height: Math.max(0, height - TOOLBAR_HEIGHT) });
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

  view = new WebContentsView({
    webPreferences: {
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true
    }
  });
  win.contentView.addChildView(view);
  layout();

  view.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//i.test(url)) view.webContents.loadURL(url).catch(() => {});
    return { action: "deny" };
  });

  view.webContents.on("will-navigate", (event, url) => {
    try {
      if (!["http:", "https:"].includes(new URL(url).protocol)) event.preventDefault();
    } catch (_) { event.preventDefault(); }
  });

  for (const eventName of ["did-navigate", "did-navigate-in-page", "did-finish-load", "did-stop-loading", "page-title-updated"]) {
    view.webContents.on(eventName, sendState);
  }
  view.webContents.on("did-fail-load", (_event, code, description, url, isMainFrame) => {
    if (isMainFrame && win && !win.isDestroyed()) {
      win.webContents.send("browser:error", { code, description, url });
    }
  });

  win.on("resize", layout);
  win.loadFile(path.join(__dirname, "index.html")).then(() => view.webContents.loadURL(startupUrl ? safeHttpUrl(startupUrl) : HOME)).catch(console.error);
  win.on("closed", () => { win = null; view = null; });
}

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


ipcMain.handle("browser:menu", async () => {
  if (!win || win.isDestroyed()) return;
  const choice = await dialog.showMessageBox(win, {
    type: "info",
    title: "Osei Browser",
    message: "Osei Browser settings and help",
    detail: "Manage website shortcuts, privacy and browser help.",
    buttons: ["Install website / create desktop shortcut", "Clear browsing data", "Help & support", "About Osei Browser", "Cancel"],
    cancelId: 4,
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
    await dialog.showMessageBox(win, {
      type: "info",
      title: "Osei Browser Help",
      message: "Search: type a phrase or website address in the address bar.\nBack, Forward, Reload and Home are beside the address bar.\nInstall website: open the menu and choose Install website / create desktop shortcut.\nPrivacy: open the menu and choose Clear browsing data.\nWebsite shortcuts open in Osei Browser."
    });
  } else if (choice.response === 3) {
    await dialog.showMessageBox(win, {
      type: "info",
      title: "About Osei Browser",
      message: "Osei Browser\nVersion 0.1.0\nA premium Chromium-based browser by Osei AI."
    });
  }
});

app.whenReady().then(() => {
  session.defaultSession.setPermissionRequestHandler((_wc, permission, callback) => {
    callback(["media", "geolocation", "notifications"].includes(permission));
  });
  createWindow();
  app.on("activate", () => { if (BrowserWindow.getAllWindows().length === 0) createWindow(); });
});
app.on("window-all-closed", () => { if (process.platform !== "darwin") app.quit(); });
