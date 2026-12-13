"use strict";

const TOKEN_KEY = "machine-manager.token";
const POLL_MS = 3000;
const LABELS = {
  online: "Online",
  offline: "Offline",
  booting: "Booting",
  shutting_down: "Shutting down",
};

const $ = (id) => document.getElementById(id);
const els = {
  signout: $("signout"),
  banner: $("banner"),
  login: $("login"),
  token: $("token"),
  loginError: $("login-error"),
  loading: $("loading"),
  list: $("machines"),
  toast: $("toast"),
  confirm: $("confirm"),
  confirmTitle: $("confirm-title"),
};

class AuthError extends Error {}

let token = localStorage.getItem(TOKEN_KEY);
let machines = [];
const busy = new Set();
const rows = new Map();
let pollTimer = null;
let toastTimer = null;

// ---- API ----

async function api(path, method = "GET", authToken = token) {
  let res;
  try {
    res = await fetch(path, {
      method,
      headers: { Authorization: `Bearer ${authToken}` },
      cache: "no-store",
    });
  } catch {
    throw new Error("Can't reach the agent. Check that it is running and reachable.");
  }
  if (res.status === 401) throw new AuthError("That token isn't valid.");
  if (!res.ok) {
    let detail = "";
    try {
      detail = (await res.json()).detail;
    } catch {
      // Not JSON, for example a proxy error page.
    }
    throw new Error(detail || `The agent answered with HTTP ${res.status}.`);
  }
  return res.json();
}

// ---- Polling ----

async function refresh() {
  clearTimeout(pollTimer);
  try {
    update(await api("/api/machines"));
    showBanner(null);
  } catch (e) {
    if (e instanceof AuthError) return signOut(e.message);
    showBanner(e.message);
  } finally {
    els.loading.hidden = true;
  }
  schedule();
}

function schedule() {
  clearTimeout(pollTimer);
  if (token && document.visibilityState === "visible") {
    pollTimer = setTimeout(refresh, POLL_MS);
  }
}

document.addEventListener("visibilitychange", () => {
  if (!token) return;
  if (document.visibilityState === "visible") refresh();
  else clearTimeout(pollTimer);
});

// Tell the user when a wake or shutdown ended without the expected result.
function update(next) {
  const before = new Map(machines.map((m) => [m.id, m.state]));
  for (const m of next) {
    const was = before.get(m.id);
    if (was === "booting" && m.state === "offline") {
      toast(`${m.name} didn't come online after the wake.`);
    } else if (was === "shutting_down" && m.state === "online") {
      toast(`${m.name} is still running after the shutdown.`);
    }
  }
  machines = next;
  render();
}

function replace(machine) {
  machines = machines.map((m) => (m.id === machine.id ? machine : m));
  render();
}

// ---- Actions ----

async function act(machine, action) {
  busy.add(machine.id);
  render();
  try {
    replace(await api(`/api/machines/${encodeURIComponent(machine.id)}/${action}`, "POST"));
  } catch (e) {
    if (e instanceof AuthError) return signOut(e.message);
    toast(e.message);
  } finally {
    busy.delete(machine.id);
    render();
  }
  refresh();
}

function confirmShutdown(machine) {
  els.confirmTitle.textContent = `Shut down ${machine.name}?`;
  els.confirm.returnValue = "";
  els.confirm.addEventListener(
    "close",
    () => {
      if (els.confirm.returnValue === "ok") act(machine, "shutdown");
    },
    { once: true },
  );
  els.confirm.showModal();
}

// ---- Rendering ----

function elapsed(since) {
  const s = Math.max(0, Math.floor(Date.now() / 1000 - since));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
}

function stateText(m) {
  const label = LABELS[m.state] ?? m.state;
  const pending = m.state === "booting" || m.state === "shutting_down";
  return pending && m.last_change ? `${label} · ${elapsed(m.last_change)}` : label;
}

function row(id) {
  let r = rows.get(id);
  if (r) return r;
  const li = document.createElement("li");
  li.className = "card machine";
  li.innerHTML =
    '<span class="dot" aria-hidden="true"></span>' +
    '<div class="info"><span class="name"></span><span class="state"></span></div>' +
    '<div class="action"></div>';
  r = {
    li,
    name: li.querySelector(".name"),
    state: li.querySelector(".state"),
    action: li.querySelector(".action"),
    mode: null,
  };
  rows.set(id, r);
  return r;
}

function setAction(r, m) {
  const pending = busy.has(m.id) || m.state === "booting" || m.state === "shutting_down";
  const mode = pending ? "pending" : m.state;
  if (r.mode === mode && r.machine === m.id) return;
  r.mode = mode;
  r.machine = m.id;
  r.action.replaceChildren();
  if (pending) {
    const s = document.createElement("span");
    s.className = "spinner";
    s.setAttribute("role", "progressbar");
    s.setAttribute("aria-label", "Working");
    r.action.append(s);
    return;
  }
  const b = document.createElement("button");
  b.type = "button";
  if (m.state === "online") {
    b.className = "danger";
    b.textContent = "Shut down";
    b.addEventListener("click", () => confirmShutdown(current(m.id)));
  } else {
    b.className = "primary";
    b.textContent = "Wake";
    b.addEventListener("click", () => act(current(m.id), "wake"));
  }
  r.action.append(b);
}

function current(id) {
  return machines.find((m) => m.id === id);
}

function render() {
  const seen = new Set();
  for (const m of machines) {
    const r = row(m.id);
    seen.add(m.id);
    r.li.dataset.state = m.state;
    r.name.textContent = m.name;
    r.state.textContent = stateText(m);
    setAction(r, m);
    els.list.append(r.li); // keeps the agent's order
  }
  for (const [id, r] of rows) {
    if (!seen.has(id)) {
      r.li.remove();
      rows.delete(id);
    }
  }
}

// Keep the elapsed counters ticking between polls.
setInterval(() => {
  for (const m of machines) {
    if (m.state === "booting" || m.state === "shutting_down") {
      rows.get(m.id).state.textContent = stateText(m);
    }
  }
}, 1000);

// ---- Messages ----

function showBanner(message) {
  els.banner.hidden = !message;
  els.banner.textContent = message ?? "";
}

function toast(message) {
  clearTimeout(toastTimer);
  els.toast.textContent = message;
  els.toast.hidden = false;
  toastTimer = setTimeout(() => (els.toast.hidden = true), 6000);
}

// ---- Sign in ----

function showLogin(error) {
  clearTimeout(pollTimer);
  machines = [];
  render();
  showBanner(null);
  els.loading.hidden = true;
  els.signout.hidden = true;
  els.login.hidden = false;
  els.loginError.hidden = !error;
  els.loginError.textContent = error ?? "";
  els.token.value = "";
  els.token.focus();
}

function signOut(error) {
  token = null;
  localStorage.removeItem(TOKEN_KEY);
  showLogin(error);
}

async function signIn(candidate) {
  const list = await api("/api/machines", "GET", candidate);
  token = candidate;
  localStorage.setItem(TOKEN_KEY, token);
  els.login.hidden = true;
  els.signout.hidden = false;
  update(list);
  schedule();
}

els.login.addEventListener("submit", async (event) => {
  event.preventDefault();
  const candidate = els.token.value.trim();
  const button = els.login.querySelector("button[type=submit]");
  button.disabled = true;
  els.loginError.hidden = true;
  try {
    await signIn(candidate);
  } catch (e) {
    els.loginError.textContent = e.message;
    els.loginError.hidden = false;
  } finally {
    button.disabled = false;
  }
});

els.signout.addEventListener("click", () => signOut());

// A link of the form https://<agent>/#token=<token> signs this browser in. The
// fragment never reaches the server, and it is removed from the address bar here.
async function start() {
  const fromLink = new URLSearchParams(location.hash.slice(1)).get("token");
  if (fromLink) {
    history.replaceState(null, "", location.pathname + location.search);
    try {
      return await signIn(fromLink);
    } catch (e) {
      return showLogin(e.message);
    }
  }
  if (!token) return showLogin();
  els.signout.hidden = false;
  els.loading.hidden = false;
  refresh();
}

start();
