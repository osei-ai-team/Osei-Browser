const express = require("express");
const path = require("node:path");

const app = express();
const PORT = Number(process.env.PORT) || 3000;
const HOST = "0.0.0.0";

const PUBLIC_DIR = path.join(__dirname, "public");
const DESKTOP_DIR = path.join(__dirname, "desktop");

const APP_CONFIG = {
  name: "Osei Browser",
  tagline: "BROWSE BEYOND LIMITS",
  version: "0.1.0",
  author: "Osei AI",
  defaultHome: "osei://home",
  aiProviders: [
    { name: "Google Gemini", url: "https://gemini.google.com" },
    { name: "ChatGPT", url: "https://chatgpt.com" },
    { name: "Microsoft Copilot", url: "https://copilot.microsoft.com" },
    { name: "Perplexity", url: "https://www.perplexity.ai" }
  ],
  searchEngines: [
    { name: "Google", template: "https://www.google.com/search?q=" },
    { name: "Bing", template: "https://www.bing.com/search?q=" },
    { name: "DuckDuckGo", template: "https://duckduckgo.com/?q=" },
    { name: "Yahoo", template: "https://search.yahoo.com/search?p=" }
  ],
  voiceLanguages: [
    { label: "English (US)", code: "en-US" },
    { label: "English (UK)", code: "en-GB" },
    { label: "French", code: "fr-FR" },
    { label: "Spanish", code: "es-ES" }
  ]
};

app.disable("x-powered-by");

app.get("/api/config", (_req, res) => {
  res.json(APP_CONFIG);
});

app.get("/osei-browser.svg", (_req, res) => {
  res.sendFile(path.join(DESKTOP_DIR, "osei-browser.svg"));
});

app.get("/favicon.ico", (_req, res) => {
  res.sendFile(path.join(DESKTOP_DIR, "osei-browser.ico"));
});

app.use(express.static(PUBLIC_DIR, { maxAge: "1h" }));

app.use((req, res) => {
  if (req.path.startsWith("/api/")) {
    return res.status(404).json({ error: "Not found" });
  }
  return res.sendFile(path.join(PUBLIC_DIR, "index.html"));
});

app.listen(PORT, HOST, () => {
  console.log(`Osei Browser web preview running at http://${HOST}:${PORT}`);
});
