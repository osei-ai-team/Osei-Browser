(() => {
  const STORAGE_KEYS = {
    settings: "osei_browser_web_settings_v1",
    bookmarks: "osei_browser_web_bookmarks_v1",
    history: "osei_browser_web_history_v1"
  };

  const DEFAULT_CONFIG = {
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

  const QUICK_SITES = [
    { title: "Google", url: "https://www.google.com", sub: "Search the web" },
    { title: "Wikipedia", url: "https://en.wikipedia.org/wiki/Main_Page", sub: "Embeds in preview" },
    { title: "Example.com", url: "https://example.com", sub: "Embeds in preview" },
    { title: "GitHub", url: "https://github.com", sub: "Code & repositories" }
  ];

  // Major sites that send X-Frame-Options or CSP frame-ancestors blocking iframe embedding
  const FRAME_BLOCKED_HOSTS = [
    "google.com",
    "gemini.google.com",
    "chatgpt.com",
    "openai.com",
    "copilot.microsoft.com",
    "microsoft.com",
    "bing.com",
    "perplexity.ai",
    "duckduckgo.com",
    "yahoo.com",
    "search.yahoo.com",
    "github.com",
    "youtube.com",
    "facebook.com",
    "instagram.com",
    "x.com",
    "twitter.com",
    "reddit.com",
    "linkedin.com"
  ];

  const DEFAULT_SETTINGS = {
    voiceEnabled: true,
    voiceLanguage: "en-US",
    aiEnabled: true,
    aiProviderIndex: 0,
    searchEngineIndex: 0,
    homeUrl: "osei://home"
  };

  let appConfig = { ...DEFAULT_CONFIG };
  let settings = loadJson(STORAGE_KEYS.settings, { ...DEFAULT_SETTINGS });
  let bookmarks = loadJson(STORAGE_KEYS.bookmarks, []);
  let historyItems = loadJson(STORAGE_KEYS.history, []);
  let tabs = [];
  let activeTabId = null;
  let nextTabId = 1;
  let toastTimer = null;
  let activeRecognition = null;

  // DOM references
  const addressForm = document.getElementById("addressForm");
  const addressInput = document.getElementById("address");
  const lockIcon = document.getElementById("lockIcon");
  const backBtn = document.getElementById("back");
  const forwardBtn = document.getElementById("forward");
  const reloadBtn = document.getElementById("reload");
  const homeBtn = document.getElementById("home");
  const brandHome = document.getElementById("brandHome");
  const tabsBtn = document.getElementById("tabs");
  const tabCountEl = document.getElementById("tabCount");
  const bookmarkBtn = document.getElementById("bookmark");
  const voiceBtn = document.getElementById("voice");
  const aiBtn = document.getElementById("ai");
  const menuBtn = document.getElementById("menu");

  const pageBar = document.getElementById("pageBar");
  const pageBarLock = document.getElementById("pageBarLock");
  const pageBarUrl = document.getElementById("pageBarUrl");
  const readAloudBar = document.getElementById("readAloudBar");
  const openExternalBar = document.getElementById("openExternalBar");
  const browserFrame = document.getElementById("browserFrame");
  const surface = document.getElementById("surface");

  const modalBackdrop = document.getElementById("modalBackdrop");
  const modalTitle = document.getElementById("modalTitle");
  const modalBody = document.getElementById("modalBody");
  const modalFooter = document.getElementById("modalFooter");
  const modalClose = document.getElementById("modalClose");
  const toastEl = document.getElementById("toast");

  function loadJson(key, fallback) {
    try {
      const raw = localStorage.getItem(key);
      if (!raw) return fallback;
      const parsed = JSON.parse(raw);
      if (Array.isArray(fallback)) return Array.isArray(parsed) ? parsed : fallback;
      return parsed && typeof parsed === "object" ? { ...fallback, ...parsed } : fallback;
    } catch (_) {
      return fallback;
    }
  }

  function saveJson(key, value) {
    try {
      localStorage.setItem(key, JSON.stringify(value));
    } catch (_) {}
  }

  function showToast(message) {
    toastEl.textContent = message;
    toastEl.classList.add("show");
    if (toastTimer) clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toastEl.classList.remove("show"), 3200);
  }

  function el(tag, attrs = {}, children = []) {
    const node = document.createElement(tag);
    for (const [key, value] of Object.entries(attrs)) {
      if (key === "className") node.className = value;
      else if (key === "textContent") node.textContent = value;
      else if (key.startsWith("on") && typeof value === "function") {
        node.addEventListener(key.slice(2).toLowerCase(), value);
      } else if (value !== undefined && value !== null) {
        node.setAttribute(key, String(value));
      }
    }
    for (const child of children) {
      if (child === null || child === undefined) continue;
      node.appendChild(typeof child === "string" ? document.createTextNode(child) : child);
    }
    return node;
  }

  function getSearchEngine() {
    const list = appConfig.searchEngines;
    const idx = Math.min(Math.max(0, Number(settings.searchEngineIndex) || 0), list.length - 1);
    return list[idx];
  }

  function getAiProvider() {
    const list = appConfig.aiProviders;
    const idx = Math.min(Math.max(0, Number(settings.aiProviderIndex) || 0), list.length - 1);
    return list[idx];
  }

  function safeHttpUrl(value) {
    const input = String(value || "").trim();
    if (!input || input === "osei://home") return "osei://home";

    if (/^[a-zA-Z][a-zA-Z\d+.-]*:\/\//.test(input)) {
      try {
        const parsed = new URL(input);
        if (parsed.protocol === "http:" || parsed.protocol === "https:") return parsed.href;
      } catch (_) {}
      return getSearchEngine().template + encodeURIComponent(input);
    }

    if (!input.includes(" ") && input.includes(".")) {
      try {
        const candidate = new URL("https://" + input);
        if (candidate.protocol === "http:" || candidate.protocol === "https:") return candidate.href;
      } catch (_) {}
    }

    return getSearchEngine().template + encodeURIComponent(input);
  }

  function getHost(url) {
    try {
      return new URL(url).hostname.toLowerCase().replace(/^www\./, "");
    } catch (_) {
      return "";
    }
  }

  function isLikelyFrameBlocked(url) {
    const host = getHost(url);
    if (!host) return false;
    return FRAME_BLOCKED_HOSTS.some((blocked) => host === blocked || host.endsWith("." + blocked));
  }

  function titleForUrl(url) {
    if (url === "osei://home") return "New Tab";
    try {
      const parsed = new URL(url);
      if (parsed.searchParams.get("q")) {
        return `Search: ${parsed.searchParams.get("q")}`;
      }
      if (parsed.searchParams.get("p")) {
        return `Search: ${parsed.searchParams.get("p")}`;
      }
      return parsed.hostname.replace(/^www\./, "") || url;
    } catch (_) {
      return url;
    }
  }

  function getActiveTab() {
    return tabs.find((tab) => tab.id === activeTabId) || tabs[0] || null;
  }

  function recordHistory(url, title) {
    if (!url || !/^https?:\/\//i.test(url)) return;
    historyItems = [
      { url, title: title || titleForUrl(url), visitedAt: new Date().toISOString() },
      ...historyItems.filter((item) => item.url !== url)
    ].slice(0, 60);
    saveJson(STORAGE_KEYS.history, historyItems);
  }

  function isBookmarked(url) {
    return bookmarks.some((item) => item.url === url);
  }

  function createTab(initialUrl = settings.homeUrl || "osei://home", activate = true) {
    const url = safeHttpUrl(initialUrl);
    const tab = {
      id: nextTabId++,
      history: [url],
      index: 0,
      forceFrame: false
    };
    tabs.push(tab);
    if (activate || !activeTabId) activeTabId = tab.id;
    render();
    return tab;
  }

  function closeTab(tabId) {
    if (tabs.length <= 1) {
      navigateTab(tabs[0], "osei://home");
      return;
    }
    const idx = tabs.findIndex((t) => t.id === tabId);
    if (idx === -1) return;
    tabs.splice(idx, 1);
    if (activeTabId === tabId) {
      activeTabId = tabs[Math.max(0, idx - 1)].id;
    }
    render();
  }

  function navigateTab(tab, rawInput) {
    if (!tab) return;
    const url = safeHttpUrl(rawInput);
    const nextHistory = tab.history.slice(0, tab.index + 1);
    if (nextHistory[nextHistory.length - 1] !== url) {
      nextHistory.push(url);
    }
    tab.history = nextHistory;
    tab.index = nextHistory.length - 1;
    tab.forceFrame = false;
    if (url !== "osei://home") {
      recordHistory(url, titleForUrl(url));
    }
    render();
  }

  function applySettingsUi() {
    const engine = getSearchEngine();
    const provider = getAiProvider();
    addressInput.placeholder = `Search ${engine.name} or enter a website`;
    voiceBtn.disabled = !settings.voiceEnabled;
    voiceBtn.title = settings.voiceEnabled
      ? `Voice search (${settings.voiceLanguage})`
      : "Voice search is off";
    aiBtn.disabled = !settings.aiEnabled;
    aiBtn.title = settings.aiEnabled
      ? `Open ${provider.name}`
      : "AI assistant is off";
  }

  function renderHomeSurface() {
    surface.innerHTML = "";
    const engine = getSearchEngine();
    const provider = getAiProvider();

    const searchInput = el("input", {
      type: "text",
      placeholder: `Search ${engine.name} or enter a website`,
      autocomplete: "off",
      spellcheck: "false",
      "aria-label": "Start page search"
    });

    const searchForm = el(
      "form",
      {
        className: "home-search",
        onsubmit: (e) => {
          e.preventDefault();
          const val = searchInput.value.trim();
          if (!val) return;
          navigateTab(getActiveTab(), val);
        }
      },
      [
        el("span", { className: "lock", textContent: "●", "aria-hidden": "true" }),
        searchInput,
        el("button", { type: "submit", textContent: "Go" })
      ]
    );

    const quickGrid = el(
      "div",
      { className: "grid" },
      QUICK_SITES.map((site) =>
        el(
          "button",
          {
            type: "button",
            className: "tile",
            onclick: () => navigateTab(getActiveTab(), site.url)
          },
          [
            el("span", { className: "tile-title", textContent: site.title }),
            el("span", { className: "tile-sub", textContent: site.sub })
          ]
        )
      )
    );

    const aiGrid = el(
      "div",
      { className: "grid" },
      appConfig.aiProviders.map((ai, index) =>
        el(
          "button",
          {
            type: "button",
            className: "tile",
            onclick: () => {
              settings.aiProviderIndex = index;
              saveJson(STORAGE_KEYS.settings, settings);
              applySettingsUi();
              if (!settings.aiEnabled) {
                showToast("Enable AI assistant in AI Settings.");
                return;
              }
              navigateTab(getActiveTab(), ai.url);
            }
          },
          [
            el("span", { className: "tile-title", textContent: ai.name }),
            el("span", {
              className: "tile-sub",
              textContent: ai.name === provider.name ? "Selected AI assistant" : "Web AI assistant"
            })
          ]
        )
      )
    );

    const children = [
      el("img", { className: "home-logo", src: "/osei-browser.svg", alt: "Osei Browser logo" }),
      el("h1", { textContent: appConfig.name }),
      el("p", { className: "home-tagline", textContent: appConfig.tagline }),
      searchForm,
      el("div", { className: "section-title", textContent: "Quick Access" }),
      quickGrid,
      el("div", { className: "section-title", textContent: "AI Assistants" }),
      aiGrid
    ];

    if (bookmarks.length > 0) {
      children.push(el("div", { className: "section-title", textContent: "Bookmarks" }));
      children.push(
        el(
          "div",
          { className: "grid" },
          bookmarks.slice(0, 8).map((item) =>
            el(
              "button",
              {
                type: "button",
                className: "tile",
                onclick: () => navigateTab(getActiveTab(), item.url)
              },
              [
                el("span", { className: "tile-title", textContent: item.title || titleForUrl(item.url) }),
                el("span", { className: "tile-sub", textContent: getHost(item.url) || item.url })
              ]
            )
          )
        )
      );
    }

    surface.appendChild(el("div", { className: "home-inner" }, children));
  }

  function renderBlockedCard(tab, url) {
    surface.innerHTML = "";
    const host = getHost(url) || url;
    const isSearch = url.includes("search?q=") || url.includes("duckduckgo.com/?q=") || url.includes("search?p=");

    const card = el("div", { className: "notice-card" }, [
      el("img", { className: "home-logo", src: "/osei-browser.svg", alt: "Osei Browser logo" }),
      el("h2", {
        textContent: isSearch ? `Search results on ${host}` : `${host} restricts embedded viewing`
      }),
      el("p", {
        textContent: "In the Windows and Android builds, Chromium/WebView displays this site directly. Standard web browsers prevent embedding sites that send X-Frame-Options headers, so you can open it safely in a new tab."
      }),
      el("span", { className: "notice-url", textContent: url }),
      el("div", { className: "notice-actions" }, [
        el("a", {
          className: "btn primary",
          href: url,
          target: "_blank",
          rel: "noopener noreferrer",
          textContent: isSearch ? "Open search results ↗" : `Open ${host} in new tab ↗`
        }),
        el("button", {
          type: "button",
          className: "btn",
          textContent: "Try embedded view",
          onclick: () => {
            tab.forceFrame = true;
            render();
          }
        }),
        el("button", {
          type: "button",
          className: "btn",
          textContent: "Back to Home",
          onclick: () => navigateTab(tab, "osei://home")
        })
      ])
    ]);

    surface.appendChild(card);
  }

  function render() {
    applySettingsUi();
    const tab = getActiveTab();
    if (!tab) return;

    const currentUrl = tab.history[tab.index] || "osei://home";
    const isHome = currentUrl === "osei://home";
    const isHttps = currentUrl.startsWith("https://");
    const tabTitle = titleForUrl(currentUrl);

    if (document.activeElement !== addressInput) {
      addressInput.value = isHome ? "" : currentUrl;
    }

    document.title = isHome ? appConfig.name : `${tabTitle} — ${appConfig.name}`;
    backBtn.disabled = tab.index <= 0;
    forwardBtn.disabled = tab.index >= tab.history.length - 1;
    tabCountEl.textContent = String(tabs.length);
    tabsBtn.title = `Manage tabs (${tabs.length} open)`;

    lockIcon.classList.toggle("insecure", !isHome && !isHttps);
    pageBarLock.classList.toggle("insecure", !isHttps);

    bookmarkBtn.classList.toggle("active", !isHome && isBookmarked(currentUrl));
    bookmarkBtn.disabled = isHome;

    if (isHome) {
      pageBar.classList.remove("visible");
      browserFrame.classList.remove("visible");
      browserFrame.removeAttribute("src");
      surface.style.display = "flex";
      renderHomeSurface();
      return;
    }

    pageBar.classList.add("visible");
    pageBarUrl.textContent = currentUrl;
    openExternalBar.href = currentUrl;

    if (isLikelyFrameBlocked(currentUrl) && !tab.forceFrame) {
      browserFrame.classList.remove("visible");
      browserFrame.removeAttribute("src");
      surface.style.display = "flex";
      renderBlockedCard(tab, currentUrl);
    } else {
      surface.style.display = "none";
      browserFrame.classList.add("visible");
      if (browserFrame.getAttribute("src") !== currentUrl) {
        browserFrame.setAttribute("src", currentUrl);
      }
    }
  }

  function closeModal() {
    modalBackdrop.classList.remove("open");
    modalBody.innerHTML = "";
    modalFooter.innerHTML = "";
  }

  function openModal(title, bodyNodes = [], footerNodes = []) {
    modalTitle.textContent = title;
    modalBody.innerHTML = "";
    modalFooter.innerHTML = "";
    for (const node of bodyNodes) modalBody.appendChild(node);
    if (footerNodes.length === 0) {
      footerNodes = [el("button", { type: "button", className: "btn", textContent: "Done", onclick: closeModal })];
    }
    for (const node of footerNodes) modalFooter.appendChild(node);
    modalBackdrop.classList.add("open");
  }

  function readCurrentPageAloud() {
    if (!("speechSynthesis" in window)) {
      showToast("Speech synthesis is not available in this browser.");
      return;
    }
    const tab = getActiveTab();
    const url = tab ? tab.history[tab.index] : "osei://home";
    const text =
      url === "osei://home"
        ? "Osei Browser. Browse beyond limits. Enter a website address or search query in the address bar."
        : (surface.style.display !== "none" ? surface.innerText : `Currently viewing ${titleForUrl(url)} at ${getHost(url)}.`).slice(0, 4000);

    try {
      window.speechSynthesis.cancel();
      const utterance = new SpeechSynthesisUtterance(text);
      utterance.lang = settings.voiceLanguage || "en-US";
      window.speechSynthesis.speak(utterance);
      showToast("Reading current view aloud...");
    } catch (_) {
      showToast("Could not start speech synthesis.");
    }
  }

  function showTabsModal() {
    const active = getActiveTab();
    const items = [
      el("p", { className: "modal-note", textContent: `Open tabs: ${tabs.length}` }),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () => {
          createTab(settings.homeUrl || "osei://home", true);
          closeModal();
        }
      }, [el("span", { textContent: "＋ New tab" })]),
      el("button", {
        type: "button",
        className: "list-btn danger",
        onclick: () => {
          if (active) closeTab(active.id);
          closeModal();
        }
      }, [el("span", { textContent: "Close current tab" })])
    ];

    tabs.forEach((tab, idx) => {
      const url = tab.history[tab.index] || "osei://home";
      const isActive = active && tab.id === active.id;
      items.push(
        el("button", {
          type: "button",
          className: `list-btn${isActive ? " active" : ""}`,
          onclick: () => {
            activeTabId = tab.id;
            render();
            closeModal();
          }
        }, [
          el("span", { className: "list-btn-main" }, [
            el("span", { textContent: `${isActive ? "✓ " : ""}${idx + 1}. ${titleForUrl(url)}` }),
            el("span", { className: "list-btn-sub", textContent: url === "osei://home" ? "Start page" : url })
          ])
        ])
      );
    });

    openModal("Osei Browser tabs", items);
  }

  function downloadWebsiteShortcut() {
    const tab = getActiveTab();
    const url = tab ? tab.history[tab.index] : "osei://home";
    const targetUrl = url === "osei://home" ? window.location.origin : url;
    const rawTitle = titleForUrl(url).replace(/[\\/:*?"<>|]/g, "-").trim().slice(0, 70) || "Website";
    const fileContent = `[InternetShortcut]\r\nURL=${targetUrl}\r\n`;
    const blob = new Blob([fileContent], { type: "text/plain;charset=utf-8" });
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = `${rawTitle} - Osei Browser.url`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    setTimeout(() => URL.revokeObjectURL(link.href), 1000);
    showToast("Shortcut file downloaded.");
  }

  function showVoiceSettings() {
    const body = [
      el("p", {
        className: "modal-note",
        textContent: `Voice search: ${settings.voiceEnabled ? "On" : "Off"}\nLanguage: ${settings.voiceLanguage}\nTurn voice search on or off, choose a language, or read the current view aloud.`
      }),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () => {
          settings.voiceEnabled = !settings.voiceEnabled;
          saveJson(STORAGE_KEYS.settings, settings);
          applySettingsUi();
          showVoiceSettings();
        }
      }, [el("span", { textContent: settings.voiceEnabled ? "Turn voice search off" : "Turn voice search on" })]),
      ...appConfig.voiceLanguages.map((lang) =>
        el("button", {
          type: "button",
          className: `list-btn${settings.voiceLanguage === lang.code ? " active" : ""}`,
          onclick: () => {
            settings.voiceLanguage = lang.code;
            saveJson(STORAGE_KEYS.settings, settings);
            applySettingsUi();
            showVoiceSettings();
          }
        }, [
          el("span", { textContent: `${settings.voiceLanguage === lang.code ? "✓ " : ""}${lang.label}` }),
          el("span", { className: "list-btn-sub", textContent: lang.code })
        ])
      ),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () => {
          closeModal();
          readCurrentPageAloud();
        }
      }, [el("span", { textContent: "Read current page aloud" })])
    ];

    openModal("Voice Settings", body, [
      el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal }),
      el("button", { type: "button", className: "btn primary", textContent: "Done", onclick: closeModal })
    ]);
  }

  function showAiSettings() {
    const provider = getAiProvider();
    const body = [
      el("p", {
        className: "modal-note",
        textContent: `AI assistant: ${settings.aiEnabled ? "On" : "Off"}\nSelected provider: ${provider.name}\nChoose a web-based AI assistant. Osei Browser does not require a paid API key.`
      }),
      ...appConfig.aiProviders.map((ai, idx) =>
        el("button", {
          type: "button",
          className: `list-btn${settings.aiProviderIndex === idx ? " active" : ""}`,
          onclick: () => {
            settings.aiProviderIndex = idx;
            saveJson(STORAGE_KEYS.settings, settings);
            applySettingsUi();
            render();
            showAiSettings();
          }
        }, [
          el("span", { textContent: `${settings.aiProviderIndex === idx ? "✓ " : ""}${ai.name}` }),
          el("span", { className: "list-btn-sub", textContent: ai.url })
        ])
      ),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () => {
          settings.aiEnabled = !settings.aiEnabled;
          saveJson(STORAGE_KEYS.settings, settings);
          applySettingsUi();
          showAiSettings();
        }
      }, [el("span", { textContent: settings.aiEnabled ? "Disable AI" : "Enable AI" })]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () => {
          closeModal();
          openAiAssistant();
        }
      }, [el("span", { textContent: "Open selected AI" })])
    ];

    openModal("AI Settings", body, [
      el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal }),
      el("button", { type: "button", className: "btn primary", textContent: "Done", onclick: closeModal })
    ]);
  }

  function showSearchEngineSettings() {
    const body = appConfig.searchEngines.map((engine, idx) =>
      el("button", {
        type: "button",
        className: `list-btn${settings.searchEngineIndex === idx ? " active" : ""}`,
        onclick: () => {
          settings.searchEngineIndex = idx;
          saveJson(STORAGE_KEYS.settings, settings);
          applySettingsUi();
          showToast(`Search engine set to ${engine.name}.`);
          showMenuModal();
        }
      }, [el("span", { textContent: `${settings.searchEngineIndex === idx ? "✓ " : ""}${engine.name}` })])
    );

    openModal("Search engine", body, [
      el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal })
    ]);
  }

  function showHomepageSettings() {
    const input = el("input", {
      type: "text",
      id: "homeUrlInput",
      value: settings.homeUrl || "osei://home",
      placeholder: "osei://home or https://example.com"
    });
    openModal(
      "Homepage",
      [
        el("div", { className: "form-field" }, [
          el("label", { for: "homeUrlInput", textContent: "Homepage URL (use osei://home for the Start Page)" }),
          input
        ])
      ],
      [
        el("button", { type: "button", className: "btn", textContent: "Cancel", onclick: showMenuModal }),
        el("button", {
          type: "button",
          className: "btn primary",
          textContent: "Save",
          onclick: () => {
            const val = input.value.trim();
            if (!val || val === "osei://home") {
              settings.homeUrl = "osei://home";
            } else {
              settings.homeUrl = safeHttpUrl(val);
            }
            saveJson(STORAGE_KEYS.settings, settings);
            showToast("Homepage updated.");
            showMenuModal();
          }
        })
      ]
    );
  }

  function showBookmarksModal() {
    if (bookmarks.length === 0) {
      openModal("Bookmarks", [el("p", { className: "modal-note", textContent: "Nothing saved yet. Use ★ in the toolbar to bookmark a website." })], [
        el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal })
      ]);
      return;
    }

    const body = bookmarks.map((item, idx) =>
      el("div", { className: "row-item" }, [
        el("button", {
          type: "button",
          className: "list-btn",
          onclick: () => {
            navigateTab(getActiveTab(), item.url);
            closeModal();
          }
        }, [
          el("span", { className: "list-btn-main" }, [
            el("span", { textContent: item.title || titleForUrl(item.url) }),
            el("span", { className: "list-btn-sub", textContent: item.url })
          ])
        ]),
        el("button", {
          type: "button",
          className: "icon-del",
          title: "Remove bookmark",
          textContent: "✕",
          onclick: () => {
            bookmarks.splice(idx, 1);
            saveJson(STORAGE_KEYS.bookmarks, bookmarks);
            render();
            showBookmarksModal();
          }
        })
      ])
    );

    openModal("Bookmarks", body, [
      el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal }),
      el("button", { type: "button", className: "btn primary", textContent: "Done", onclick: closeModal })
    ]);
  }

  function showHistoryModal() {
    if (historyItems.length === 0) {
      openModal("History", [el("p", { className: "modal-note", textContent: "No browsing history yet." })], [
        el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal })
      ]);
      return;
    }

    const body = historyItems.map((item) =>
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () => {
          navigateTab(getActiveTab(), item.url);
          closeModal();
        }
      }, [
        el("span", { className: "list-btn-main" }, [
          el("span", { textContent: item.title || titleForUrl(item.url) }),
          el("span", { className: "list-btn-sub", textContent: item.url })
        ])
      ])
    );

    openModal("Browsing history", body, [
      el("button", {
        type: "button",
        className: "btn danger",
        textContent: "Clear history",
        onclick: () => {
          historyItems = [];
          saveJson(STORAGE_KEYS.history, historyItems);
          showToast("History cleared.");
          showHistoryModal();
        }
      }),
      el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal })
    ]);
  }

  function showClearDataModal() {
    openModal(
      "Clear browsing data",
      [
        el("p", {
          className: "modal-note",
          textContent: "Clear saved history and reset open tabs in this web preview? Bookmarks are kept unless you choose to remove them."
        })
      ],
      [
        el("button", { type: "button", className: "btn", textContent: "Cancel", onclick: showMenuModal }),
        el("button", {
          type: "button",
          className: "btn danger",
          textContent: "Clear data",
          onclick: () => {
            historyItems = [];
            saveJson(STORAGE_KEYS.history, historyItems);
            tabs = [];
            activeTabId = null;
            createTab("osei://home", true);
            closeModal();
            showToast("Browsing data cleared.");
          }
        })
      ]
    );
  }

  function showMenuModal() {
    const engine = getSearchEngine();
    const provider = getAiProvider();

    const body = [
      el("p", {
        className: "modal-note",
        textContent: "Manage website shortcuts, search, bookmarks, voice, AI, privacy and help."
      }),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () => {
          closeModal();
          downloadWebsiteShortcut();
        }
      }, [el("span", { textContent: "Install website / download shortcut" })]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: showBookmarksModal
      }, [
        el("span", { textContent: "Bookmarks" }),
        el("span", { className: "list-btn-sub", textContent: `${bookmarks.length} saved` })
      ]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: showHistoryModal
      }, [
        el("span", { textContent: "History" }),
        el("span", { className: "list-btn-sub", textContent: `${historyItems.length} visited` })
      ]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: showSearchEngineSettings
      }, [
        el("span", { textContent: "Search engine" }),
        el("span", { className: "list-btn-sub", textContent: engine.name })
      ]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: showHomepageSettings
      }, [
        el("span", { textContent: "Homepage" }),
        el("span", { className: "list-btn-sub", textContent: settings.homeUrl || "osei://home" })
      ]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: showVoiceSettings
      }, [
        el("span", { textContent: "Voice Settings" }),
        el("span", { className: "list-btn-sub", textContent: settings.voiceEnabled ? settings.voiceLanguage : "Off" })
      ]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: showAiSettings
      }, [
        el("span", { textContent: "AI Settings" }),
        el("span", { className: "list-btn-sub", textContent: settings.aiEnabled ? provider.name : "Off" })
      ]),
      el("button", {
        type: "button",
        className: "list-btn danger",
        onclick: showClearDataModal
      }, [el("span", { textContent: "Clear browsing data" })]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () =>
          openModal("Osei Browser Help", [
            el("p", {
              className: "modal-note",
              textContent:
                "Search: type a phrase or website address in the address bar.\nBack, Forward, Reload and Home are beside the address bar.\nTabs: use the tab counter button to switch, open, or close tabs.\nVoice: use the microphone button and enable Voice Search in Voice Settings.\nAI: choose an assistant in AI Settings, then use the AI button.\nInstall website: download a .url shortcut file from the menu.\nPrivacy: use Clear browsing data."
            })
          ], [el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal })])
      }, [el("span", { textContent: "Help & support" })]),
      el("button", {
        type: "button",
        className: "list-btn",
        onclick: () =>
          openModal("About Osei Browser", [
            el("p", {
              className: "modal-note",
              textContent: `${appConfig.name}\nVersion ${appConfig.version}\nA Chromium-based browser by ${appConfig.author}.\n\nThis web preview replicates Osei Browser's core toolbar, tabs, bookmarks, history, voice, and AI controls.`
            })
          ], [el("button", { type: "button", className: "btn", textContent: "Back", onclick: showMenuModal })])
      }, [el("span", { textContent: "About Osei Browser" })])
    ];

    openModal("Osei Browser", body);
  }

  function openAiAssistant() {
    if (!settings.aiEnabled) {
      showToast("AI assistant is turned off. Enable it in AI Settings.");
      return;
    }
    navigateTab(getActiveTab(), getAiProvider().url);
  }

  function toggleBookmark() {
    const tab = getActiveTab();
    if (!tab) return;
    const url = tab.history[tab.index];
    if (!url || url === "osei://home") return;

    const existingIdx = bookmarks.findIndex((item) => item.url === url);
    if (existingIdx >= 0) {
      bookmarks.splice(existingIdx, 1);
      showToast("Bookmark removed.");
    } else {
      bookmarks.unshift({ url, title: titleForUrl(url) });
      showToast("Bookmark saved.");
    }
    saveJson(STORAGE_KEYS.bookmarks, bookmarks);
    render();
  }

  function startVoiceSearch() {
    if (!settings.voiceEnabled) {
      showToast("Turn on Voice Search in Osei Browser Voice Settings.");
      return;
    }
    const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition;
    if (!Recognition) {
      showToast("Voice recognition is not available in this browser.");
      return;
    }
    if (activeRecognition) {
      try { activeRecognition.stop(); } catch (_) {}
      activeRecognition = null;
      voiceBtn.classList.remove("listening");
      return;
    }
    try {
      const recognition = new Recognition();
      activeRecognition = recognition;
      recognition.lang = settings.voiceLanguage || "en-US";
      recognition.interimResults = false;
      recognition.maxAlternatives = 1;
      voiceBtn.classList.add("listening");
      showToast(`Listening (${recognition.lang})...`);

      recognition.onresult = (event) => {
        const spoken = event.results?.[0]?.[0]?.transcript || "";
        if (spoken) {
          addressInput.value = spoken;
          navigateTab(getActiveTab(), spoken);
        }
      };
      recognition.onerror = (event) => {
        showToast(`Voice search could not start: ${event.error}`);
      };
      recognition.onend = () => {
        activeRecognition = null;
        voiceBtn.classList.remove("listening");
      };
      recognition.start();
    } catch (_) {
      activeRecognition = null;
      voiceBtn.classList.remove("listening");
      showToast("Voice search could not start.");
    }
  }

  // Event wiring
  addressForm.addEventListener("submit", (e) => {
    e.preventDefault();
    const val = addressInput.value.trim();
    if (!val) return;
    addressInput.blur();
    navigateTab(getActiveTab(), val);
  });

  backBtn.addEventListener("click", () => {
    const tab = getActiveTab();
    if (tab && tab.index > 0) {
      tab.index -= 1;
      tab.forceFrame = false;
      render();
    }
  });

  forwardBtn.addEventListener("click", () => {
    const tab = getActiveTab();
    if (tab && tab.index < tab.history.length - 1) {
      tab.index += 1;
      tab.forceFrame = false;
      render();
    }
  });

  reloadBtn.addEventListener("click", () => {
    const tab = getActiveTab();
    if (!tab) return;
    const url = tab.history[tab.index];
    if (url === "osei://home") {
      render();
    } else if (browserFrame.classList.contains("visible")) {
      browserFrame.setAttribute("src", "about:blank");
      setTimeout(() => browserFrame.setAttribute("src", url), 30);
    } else {
      render();
    }
  });

  homeBtn.addEventListener("click", () => navigateTab(getActiveTab(), settings.homeUrl || "osei://home"));
  brandHome.addEventListener("click", () => navigateTab(getActiveTab(), "osei://home"));
  tabsBtn.addEventListener("click", showTabsModal);
  bookmarkBtn.addEventListener("click", toggleBookmark);
  voiceBtn.addEventListener("click", startVoiceSearch);
  aiBtn.addEventListener("click", openAiAssistant);
  menuBtn.addEventListener("click", showMenuModal);
  readAloudBar.addEventListener("click", readCurrentPageAloud);

  modalClose.addEventListener("click", closeModal);
  modalBackdrop.addEventListener("click", (e) => {
    if (e.target === modalBackdrop) closeModal();
  });
  document.addEventListener("keydown", (e) => {
    if (e.key === "Escape" && modalBackdrop.classList.contains("open")) closeModal();
  });

  async function init() {
    try {
      const response = await fetch("/api/config");
      if (response.ok) {
        const remote = await response.json();
        appConfig = { ...DEFAULT_CONFIG, ...remote };
      }
    } catch (_) {}
    createTab(settings.homeUrl || "osei://home", true);
  }

  init();
})();
