(() => {
  "use strict";

  if (location.hostname !== "pokeidle.io" && location.hostname !== "www.pokeidle.io") return;
  if (window.__POKEIDLE_DECK_RESTOCK_V1__) return;
  window.__POKEIDLE_DECK_RESTOCK_V1__ = true;

  const CONFIG_KEY = "__pideck_restock_config_v1";
  const SPEND_KEY = "__pideck_restock_spend_v1";
  const TITLE_PREFIX = "__PIDECK_RESTOCK__:";
  const DEFAULTS = {
    enabled: false,
    balls: { enabled: true, min: 10, qty: 50 },
    potions: { enabled: true, min: 5, qty: 20 },
    revives: { enabled: true, min: 2, qty: 5 },
    goldReserve: 1000
  };

  let gameState = null;
  let socket = null;
  let ballCatalog = [];
  let itemCatalog = {};
  let itemPrices = new Map();
  let ownItems = [];
  let pending = new Map();
  let lastPurchase = new Map();
  let blockedUntil = new Map();
  let spendLedger = readSpendLedger();
  let itemsLoaded = false;
  let nextEvaluation = 0;
  let lastGlobalPurchase = 0;

  function integer(value, fallback, min, max) {
    const n = Number(value);
    return Number.isFinite(n) ? Math.max(min, Math.min(max, Math.floor(n))) : fallback;
  }

  function normalizeConfig(value) {
    const source = value && typeof value === "object" ? value : {};
    const section = (name, defaults) => {
      const raw = source[name] && typeof source[name] === "object" ? source[name] : {};
      return {
        enabled: raw.enabled === true,
        min: integer(raw.min, defaults.min, 0, 100000),
        qty: integer(raw.qty, defaults.qty, 1, 100000)
      };
    };
    return {
      enabled: source.enabled === true,
      balls: section("balls", DEFAULTS.balls),
      potions: section("potions", DEFAULTS.potions),
      revives: section("revives", DEFAULTS.revives),
      goldReserve: integer(source.goldReserve, DEFAULTS.goldReserve, 0, 2147483647)
    };
  }

  function readConfig() {
    try {
      return normalizeConfig(JSON.parse(localStorage.getItem(CONFIG_KEY) || "null"));
    } catch (_) {
      return normalizeConfig(DEFAULTS);
    }
  }

  function readSpendLedger() {
    try {
      const parsed = JSON.parse(localStorage.getItem(SPEND_KEY) || "[]");
      return Array.isArray(parsed)
        ? parsed.filter(x => Number.isFinite(x?.t) && Number.isFinite(x?.gold) && x.gold > 0)
        : [];
    } catch (_) {
      return [];
    }
  }

  function saveSpendLedger() {
    try {
      localStorage.setItem(SPEND_KEY, JSON.stringify(spendLedger.slice(-100)));
    } catch (_) {}
  }

  function report(event, detail = "") {
    try {
      const previous = document.title;
      const next = TITLE_PREFIX + event + (detail ? ":" + String(detail).slice(0, 120) : "");
      document.title = next;
      setTimeout(() => {
        if (document.title === next) document.title = previous;
      }, 350);
    } catch (_) {}
  }

  function mergeState(partial, full) {
    if (!partial || typeof partial !== "object") return;
    if (full || !gameState) gameState = { ...partial };
    else Object.assign(gameState, partial);
  }

  function loadItemCatalog() {
    if (itemsLoaded) return;
    itemsLoaded = true;
    fetch("/assets/items.json", { credentials: "same-origin" })
      .then(response => {
        if (!response.ok) throw new Error("HTTP " + response.status);
        return response.json();
      })
      .then(data => {
        const map = {};
        for (const item of data.items || []) {
          if (item && item.id != null) map[String(item.id)] = item;
        }
        itemCatalog = map;
        report("catalog_items_ready", String(Object.keys(map).length));
        evaluateRules();
      })
      .catch(error => {
        itemsLoaded = false;
        report("catalog_items_error", error?.name || "fetch");
      });
  }

  function receiveWelcome(message) {
    mergeState(message.estado, true);
    ballCatalog = (message.catalogoBolas || [])
      .filter(ball => ball && ball.compravel && Number(ball.priceGold) > 0)
      .map(ball => ({
        id: Number(ball.id),
        name: String(ball.nome || "Pokébola"),
        price: Number(ball.priceGold),
        catchRate: Number(ball.catchRate) || 0
      }))
      .filter(ball => Number.isInteger(ball.id) && ball.price > 0)
      .sort((a, b) => a.price - b.price);

    itemPrices = new Map(
      (message.itensCompraveis || [])
        .filter(item => item && Number(item.itemId) > 0 && Number(item.preco) > 0)
        .map(item => [Number(item.itemId), Number(item.preco)])
    );
    ownItems = Array.isArray(message.itensNossos) ? message.itensNossos : [];
    loadItemCatalog();
    report("game_connected");
    evaluateRules();
  }

  function receiveMessage(message) {
    if (!message || typeof message !== "object") return;
    if (message.t === "welcome") {
      receiveWelcome(message);
      return;
    }
    if (message.t === "estado" && gameState) {
      mergeState(message.estado, false);
      confirmPendingPurchases();
      evaluateRules();
    }
  }

  function attachSocket(ws) {
    socket = ws;
    ws.addEventListener("open", () => {
      if (socket === ws) report("socket_open");
    });
    ws.addEventListener("close", () => {
      if (socket === ws) {
        socket = null;
        report("socket_closed");
      }
    });
    ws.addEventListener("message", event => {
      if (socket !== ws || typeof event.data !== "string") return;
      try {
        receiveMessage(JSON.parse(event.data));
      } catch (_) {}
    });
  }

  const NativeWebSocket = window.WebSocket;
  window.WebSocket = new Proxy(NativeWebSocket, {
    construct(target, args, newTarget) {
      const ws = Reflect.construct(target, args, newTarget);
      try {
        const url = new URL(String(args[0]), location.href);
        if (url.host === location.host) attachSocket(ws);
      } catch (_) {}
      return ws;
    }
  });

  function mergedItems() {
    const map = { ...itemCatalog };
    for (const item of ownItems) {
      if (item && item.id != null) map[String(item.id)] = item;
    }
    return map;
  }

  function chooseBall() {
    return ballCatalog.length ? ballCatalog[0] : null;
  }

  function chooseItem(category) {
    const items = mergedItems();
    const candidates = [];
    for (const [id, item] of Object.entries(items)) {
      if (!item || item.category !== category) continue;
      const numericId = Number(id);
      const price = itemPrices.get(numericId) || Number(item.npcPrice) || 0;
      if (!Number.isInteger(numericId) || price <= 0) continue;
      candidates.push({ id: numericId, name: String(item.name || category), price });
    }
    candidates.sort((a, b) => a.price - b.price || a.id - b.id);
    return candidates[0] || null;
  }

  function inventoryCount(kind, id) {
    const inventory = kind === "ball" ? gameState?.balls : gameState?.items;
    return Math.max(0, Number(inventory?.[String(id)]) || 0);
  }

  function confirmPendingPurchases() {
    const now = Date.now();
    for (const [key, purchase] of pending) {
      const current = inventoryCount(purchase.kind, purchase.id);
      if (current > purchase.before) {
        pending.delete(key);
        report("purchase_confirmed", key + ":" + (current - purchase.before));
      } else if (now - purchase.sentAt > 20000) {
        pending.delete(key);
        blockedUntil.set(key, now + 10 * 60 * 1000);
        report("purchase_unconfirmed_paused", key);
      }
    }
  }

  function totalSpentLastHour(now) {
    spendLedger = spendLedger.filter(entry => now - entry.t < 60 * 60 * 1000);
    saveSpendLedger();
    return spendLedger.reduce((sum, entry) => sum + entry.gold, 0);
  }

  function buyRule(ruleName, kind, candidate, rule, now, config) {
    if (!candidate || !rule.enabled || rule.min <= 0) return false;
    const key = kind + ":" + candidate.id;
    const current = inventoryCount(kind, candidate.id);
    const waiting = pending.get(key);

    if (waiting) {
      if (current > waiting.before) {
        pending.delete(key);
        spendLedger.push({ t: now, gold: waiting.cost });
        saveSpendLedger();
        report("purchase_confirmed", key + ":" + (current - waiting.before));
      } else if (now - waiting.sentAt > 20000) {
        pending.delete(key);
        blockedUntil.set(key, now + 10 * 60 * 1000);
        report("purchase_unconfirmed_paused", key);
      } else {
        return false;
      }
    }

    if (current >= rule.min || (blockedUntil.get(key) || 0) > now) return false;
    if (now - (lastPurchase.get(key) || 0) < 25000) return false;
    if (now - lastGlobalPurchase < 7000) return false;

    const price = Number(candidate.price) || 0;
    const gold = Number(gameState?.gold) || 0;
    if (price <= 0) return false;

    const availableGold = Math.max(0, gold - config.goldReserve);
    const affordable = Math.floor(availableGold / price);
    const qty = Math.min(rule.qty, affordable);
    if (qty < 1) {
      report("insufficient_gold", ruleName);
      return false;
    }

    const ws = socket;
    if (!ws || ws.readyState !== NativeWebSocket.OPEN) return false;

    const packet = {
      t: "shop.buy",
      kind: kind === "ball" ? "ball" : "item",
      id: candidate.id,
      qty
    };
    try {
      ws.send(JSON.stringify(packet));
      pending.set(key, {
        kind,
        id: candidate.id,
        before: current,
        sentAt: now,
        qty,
        cost: qty * price
      });
      lastPurchase.set(key, now);
      lastGlobalPurchase = now;
      report("purchase_sent", ruleName + ":" + qty);
      return true;
    } catch (_) {
      report("purchase_send_error", ruleName);
      return false;
    }
  }

  function evaluateRules() {
    const now = Date.now();
    if (now < nextEvaluation) return;
    nextEvaluation = now + 4000 + Math.floor(Math.random() * 2000);

    const config = readConfig();
    if (!config.enabled || !gameState || !socket || socket.readyState !== NativeWebSocket.OPEN) return;

    confirmPendingPurchases();

    if (config.balls.enabled) {
      if (buyRule("balls", "ball", chooseBall(), config.balls, now, config)) return;
    }
    if (config.potions.enabled) {
      if (buyRule("potions", "item", chooseItem("heal"), config.potions, now, config)) return;
    }
    if (config.revives.enabled) {
      if (buyRule("revives", "item", chooseItem("revive"), config.revives, now, config)) return;
    }
  }

  window.addEventListener("message", event => {
    if (event.source !== window || !event.data || event.data.__pideckRestockConfig !== 1) return;
    try {
      localStorage.setItem(CONFIG_KEY, JSON.stringify(event.data.config || DEFAULTS));
      report("config_updated");
      nextEvaluation = 0;
      evaluateRules();
    } catch (_) {}
  });

  setInterval(evaluateRules, 5000);
  report("hook_ready");
})();
