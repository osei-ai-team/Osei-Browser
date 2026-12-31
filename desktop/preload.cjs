const { contextBridge, ipcRenderer } = require("electron");

contextBridge.exposeInMainWorld("oseiBrowser", {
  navigate: (value) => ipcRenderer.invoke("browser:navigate", value),
  back: () => ipcRenderer.invoke("browser:back"),
  forward: () => ipcRenderer.invoke("browser:forward"),
  reload: () => ipcRenderer.invoke("browser:reload"),
  stop: () => ipcRenderer.invoke("browser:stop"),
  home: () => ipcRenderer.invoke("browser:home"),
  state: () => ipcRenderer.invoke("browser:state"),
  menu: () => ipcRenderer.invoke("browser:menu"),
  settings: () => ipcRenderer.invoke("browser:settings"),
  openAI: () => ipcRenderer.invoke("browser:open-ai"),
  onSettings: (callback) => ipcRenderer.on("browser:settings", (_event, settings) => callback(settings)),
  onState: (callback) => ipcRenderer.on("browser:state", (_event, state) => callback(state)),
  onError: (callback) => ipcRenderer.on("browser:error", (_event, error) => callback(error))
});
