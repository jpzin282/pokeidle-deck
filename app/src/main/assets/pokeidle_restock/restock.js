(() => {
  "use strict";

  if (location.hostname !== "pokeidle.io" && location.hostname !== "www.pokeidle.io") return;
  if (window.__POKEIDLE_DECK_RESTOCK_V1__) return;
  window.__POKEIDLE_DECK_RESTOCK_V1__ = true;

  const LAST_PURCHASE_KEY = "__pideck_restock_last_purchase_v1";
  const TITLE_PREFIX = "__PIDECK_RESTOCK__:";
  const DEFAULTS = {
    enabled: false,
    balls: { enabled: true, min: 10, qty: 50 },
    potions: { enabled: true, min: 5, qty: 20 },
    revives: { enabled: true, min: 2, qty: 5 },
    goldReserve: 1000
  };

  let config = null;
  let gameState = null;
  let socket = null;
  let ballCatalog = [];
  let itemCatalog = {};
  let itemPrices = new Map();
  let ownItems = [];
  let pending = new Map();
  let lastPurchase = readLastPurchases();
  let blockedUntil = new Map();
  let lastNoGoldWarning = new Map();
  let itemsLoaded = false;
  let nextEvaluation = 0;
  let lastGlobalPurchase = 0;
  // Watch the authenticated game socket without opening a second connection.
  let lastGameMessageAt = 0;
  let heartbeatProbeAt = 0;
  let heartbeatTimeoutReported = false;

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

  config = normalizeConfig(DEFAULTS);

  function readLastPurchases() {
    try {
      const saved = JSON.parse(localStorage.getItem(LAST_PURCHASE_KEY) || "{}");
      return new Map(
        Object.entries(saved)
          .map(([key, value]) => [key, Number(value)])
          .filter(([, value]) => Number.isFinite(value) && value > 0)
      );
    } catch (_) {
      return new Map();
    }
  }

  function saveLastPurchases() {
    try {
      localStorage.setItem(LAST_PURCHASE_KEY, JSON.stringify(Object.fromEntries(lastPurchase)));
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
    lastGameMessageAt = Date.now();
    heartbeatProbeAt = 0;
    heartbeatTimeoutReported = false;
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
    ws.addEventListener("close", event => {
      if (socket === ws) {
        socket = null;
        report("socket_closed", "code=" + Number(event.code || 0));
      }
    });
    ws.addEventListener("message", event => {
      if (typeof event.data !== "string") return;
      try {
        const message = JSON.parse(event.data);
        if (message?.t === "welcome") {
          // Select the actual game socket only after its authenticated state handshake.
          socket = ws;
          receiveWelcome(message);
          evaluateRules();
        } else if (socket === ws) {
          lastGameMessageAt = Date.now();
          heartbeatProbeAt = 0;
          heartbeatTimeoutReported = false;
          if (message?.t === "pong") report("heartbeat_ok");
          receiveMessage(message);
        }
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
      if (current >= purchase.before + purchase.qty) {
        pending.delete(key);
        report("purchase_confirmed", key + ":" + (current - purchase.before));
      } else if (now - purchase.sentAt > 20000) {
        pending.delete(key);
        blockedUntil.set(key, now + 10 * 60 * 1000);
        report("purchase_unconfirmed_paused", key);
      }
    }
  }

  function buyRule(ruleName, kind, candidate, rule, now, config) {
    if (!candidate || !rule.enabled) return false;
    const key = kind + ":" + candidate.id;
    const current = inventoryCount(kind, candidate.id);
    const waiting = pending.get(key);

    if (waiting) {
      if (current >= waiting.before + waiting.qty) {
        pending.delete(key);
        report("purchase_confirmed", key + ":" + (current - waiting.before));
      } else if (now - waiting.sentAt > 20000) {
        pending.delete(key);
        blockedUntil.set(key, now + 10 * 60 * 1000);
        report("purchase_unconfirmed_paused", key);
      } else {
        return false;
      }
    }

    // Pokébolas e poções só disparam com estoque exatamente zero.
    // Revives mantêm o limite mínimo configurável anterior.
    const needsRestock = ruleName === "balls" || ruleName === "potions"
      ? current === 0
      : rule.min > 0 && current < rule.min;
    if (!needsRestock || (blockedUntil.get(key) || 0) > now) return false;
    if (now - (lastPurchase.get(key) || 0) < 25000) return false;
    if (now - lastGlobalPurchase < 7000) return false;

    const price = Number(candidate.price) || 0;
    const gold = Number(gameState?.gold) || 0;
    if (price <= 0) return false;

    const availableGold = Math.max(0, gold - config.goldReserve);
    const affordable = Math.floor(availableGold / price);
    const qty = rule.qty;
    if (affordable < qty) {
      if (now - (lastNoGoldWarning.get(ruleName) || 0) > 60000) {
        lastNoGoldWarning.set(ruleName, now);
        report("insufficient_gold", ruleName + ":need=" + (qty * price));
      }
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
      saveLastPurchases();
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

    if (!config.enabled || !gameState || !socket || socket.readyState !== NativeWebSocket.OPEN) return;

    confirmPendingPurchases();
    if (pending.size > 0) return;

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
      config = normalizeConfig(event.data.config || DEFAULTS);
      report("config_updated");
      nextEvaluation = 0;
      evaluateRules();
    } catch (_) {}
  });

  // The game protocol uses an application-level {t:"ping"} / {t:"pong"} heartbeat.
  // Only probe after inbound traffic has gone quiet; never create a parallel WebSocket.
  setInterval(() => {
    if (!socket || socket.readyState !== NativeWebSocket.OPEN) return;
    const now = Date.now();
    if (!lastGameMessageAt) lastGameMessageAt = now;
    if (!heartbeatProbeAt && now - lastGameMessageAt > 35000) {
      try {
        socket.send(JSON.stringify({ t: "ping" }));
        heartbeatProbeAt = now;
        report("heartbeat_probe_sent");
      } catch (_) {
        report("heartbeat_probe_error");
      }
      return;
    }
    if (
      heartbeatProbeAt &&
      now - heartbeatProbeAt > 12000 &&
      !heartbeatTimeoutReported
    ) {
      heartbeatTimeoutReported = true;
      report("heartbeat_timeout");
    }
  }, 5000);

  setInterval(evaluateRules, 5000);
  report("hook_ready");
})();
