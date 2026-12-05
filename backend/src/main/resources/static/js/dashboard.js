const token = localStorage.getItem("condominio_jwt");

if (!token) {
  window.location.href = "/login";
}

function logout() {
  localStorage.removeItem("condominio_jwt");
  localStorage.removeItem("condominio_user");
  window.location.href = "/login";
}

const $ = (id) => document.getElementById(id);
const show = (id, visible = true) => {
  const el = $(id);
  if (el) el.hidden = !visible;
};

$("logout-btn").addEventListener("click", logout);

const savedUser = JSON.parse(localStorage.getItem("condominio_user") || "null");
const rol = (savedUser?.rol || "").toUpperCase();
const esResidente = rol === "RESIDENTE";
const esStaff = rol === "ADMIN" || rol === "GUARDIA";

if (savedUser?.nombre) {
  $("user-info").textContent = `${savedUser.nombre} (${savedUser.rol || "USUARIO"})`;
}

/* ================= Helpers ================= */

// Solo 401 = sesión inválida (cierra sesión). Un 403 es falta de permisos y NO debe expulsar al usuario.
async function api(path, options = {}) {
  const headers = { Authorization: `Bearer ${token}`, ...(options.headers || {}) };
  if (options.body && !(options.body instanceof FormData)) {
    headers["Content-Type"] = "application/json";
  }

  const res = await fetch(path, { ...options, headers });

  if (res.status === 401) {
    logout();
    throw new Error("Sesión expirada");
  }
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err.message || `Error ${res.status} en ${path}`);
  }
  return res;
}

const apiJson = async (path, options) => (await api(path, options)).json();

const fmt = (dt) =>
  dt ? new Date(dt).toLocaleString("es-MX", { dateStyle: "short", timeStyle: "short" }) : "—";

// Los nombres de visitantes ahora los escribe gente sin cuenta: NUNCA se insertan como HTML.
function cell(content) {
  const td = document.createElement("td");
  if (content instanceof Node) td.appendChild(content);
  else td.textContent = content ?? "—";
  return td;
}

function pill(texto, clase) {
  const span = document.createElement("span");
  span.className = `pill ${clase}`;
  span.textContent = texto;
  return span;
}

function button(texto, clase, onClick) {
  const b = document.createElement("button");
  b.type = "button";
  b.className = clase;
  b.textContent = texto;
  b.addEventListener("click", onClick);
  return b;
}

const ESTADOS = {
  PENDIENTE_APROBACION: ["Pendiente", "pendiente"],
  ACTIVA: ["Aprobada", "activa"],
  USADA: ["Usada", ""],
  VENCIDA: ["Vencida", "vencida"],
  RECHAZADA: ["Rechazada", "rechazada"],
  CANCELADA: ["Cancelada", "cancelada"],
};

function duracion(entrada, salida) {
  if (!salida) return "En curso";
  const min = Math.max(0, Math.round((new Date(salida) - new Date(entrada)) / 60000));
  const h = Math.floor(min / 60);
  const m = String(min % 60).padStart(2, "0");
  return h ? `${h} h ${m} min` : `${min} min`;
}

// Pinta una tabla de historial (la misma para residente y para admin/guardia).
function renderHistorial(bodyId, msgId, lista) {
  const body = $(bodyId);
  body.replaceChildren();
  $(msgId).textContent = lista.length
    ? `${lista.length} registro(s) en el periodo.`
    : "Sin movimientos en el periodo seleccionado.";

  lista.forEach((reg) => {
    const empresa = reg.empresaVisitante ? ` (${reg.empresaVisitante})` : "";
    const tr = document.createElement("tr");
    tr.append(
      cell(`${reg.nombreVisitante}${empresa}`),
      cell(reg.tipoVisita),
      cell(fmt(reg.fechaEntrada)),
      cell(reg.fechaSalida ? fmt(reg.fechaSalida) : pill("Dentro", "dentro")),
      cell(duracion(reg.fechaEntrada, reg.fechaSalida))
    );
    body.appendChild(tr);
  });
}

/* ================= Vista RESIDENTE ================= */

let qrObjectUrl = null;

async function loadMyQr() {
  const msg = $("qr-msg");
  const img = $("qr-img");
  msg.hidden = false;
  msg.textContent = "Cargando tu código QR...";

  try {
    const res = await api("/api/residentes/mi-qr");
    const expira = res.headers.get("X-QR-Expira-En");
    $("qr-expira").textContent = expira ? `Vigente hasta el ${fmt(expira)}. Se renueva solo al vencer.` : "";
    const blob = await res.blob();
    if (qrObjectUrl) URL.revokeObjectURL(qrObjectUrl);
    qrObjectUrl = URL.createObjectURL(blob);
    img.src = qrObjectUrl;
    img.hidden = false;
    msg.hidden = true;
  } catch (err) {
    img.hidden = true;
    msg.textContent = err.message;
  }
}

async function renovarMiQr() {
  const ok = confirm(
    "Al renovar, tu QR actual dejará de funcionar y tendrás que usar el nuevo. ¿Continuar?"
  );
  if (!ok) return;

  try {
    await api("/api/residentes/mi-qr/renovar", { method: "POST" });
  } catch (err) {
    alert(err.message);
    return;
  }
  await loadMyQr();
}

async function loadMiHistorial() {
  try {
    renderHistorial("mihist-body", "mihist-msg", await apiJson("/api/accesos/mi-historial"));
  } catch (err) {
    $("mihist-msg").textContent = err.message;
  }
}

async function decidirSolicitud(id, accion) {
  try {
    await api(`/api/invitaciones/${id}/${accion}`, { method: "PATCH" });
  } catch (err) {
    alert(err.message);
  }
  await loadMisInvitaciones();
}

async function loadMisInvitaciones() {
  const body = $("inv-body");
  const msg = $("inv-msg");

  try {
    const lista = await apiJson("/api/invitaciones/mias");
    const pendientes = lista.filter((i) => i.estado === "PENDIENTE_APROBACION");

    // Pendientes primero; el backend ya las entrega de la más nueva a la más vieja.
    const ordenadas = [...pendientes, ...lista.filter((i) => i.estado !== "PENDIENTE_APROBACION")];

    body.replaceChildren();
    msg.textContent = pendientes.length
      ? `Tienes ${pendientes.length} solicitud(es) esperando tu aprobación.`
      : lista.length
        ? "No tienes solicitudes pendientes."
        : "Aún no tienes visitas.";

    ordenadas.slice(0, 30).forEach((inv) => {
      const [etiqueta, clase] = ESTADOS[inv.estado] || [inv.estado, ""];
      const empresa = inv.empresaVisitante ? ` (${inv.empresaVisitante})` : "";

      const acciones = document.createElement("div");
      acciones.className = "row-actions";
      if (inv.estado === "PENDIENTE_APROBACION") {
        acciones.append(
          button("Aprobar", "btn-primary btn-sm", () => decidirSolicitud(inv.id, "aprobar")),
          button("Rechazar", "btn-danger", () => decidirSolicitud(inv.id, "rechazar"))
        );
      } else if (inv.estado === "ACTIVA") {
        acciones.append(button("Cancelar", "btn-danger", () => decidirSolicitud(inv.id, "cancelar")));
      }

      const tr = document.createElement("tr");
      tr.append(
        cell(`${inv.nombreVisitante}${empresa}`),
        cell(inv.tipoVisita),
        cell(pill(etiqueta, clase)),
        cell(inv.estado === "PENDIENTE_APROBACION" ? "—" : fmt(inv.vigenciaFin)),
        cell(acciones)
      );
      body.appendChild(tr);
    });
  } catch (err) {
    msg.textContent = err.message;
  }
}

function initResidentView() {
  show("resident-view");
  $("qr-reload-btn").addEventListener("click", loadMyQr);
  $("qr-renew-btn").addEventListener("click", renovarMiQr);
  $("inv-reload-btn").addEventListener("click", loadMisInvitaciones);
  loadMyQr();
  loadMisInvitaciones();
  loadMiHistorial();
  // Las solicitudes de visitantes y los movimientos llegan solos: refrescamos cada 15 s.
  setInterval(() => {
    loadMisInvitaciones();
    loadMiHistorial();
  }, 15000);
}

/* ================= Vista ADMIN / GUARDIA ================= */

async function registrarSalida(id) {
  try {
    await api(`/api/accesos/${id}/salida`, { method: "PATCH" });
  } catch (err) {
    alert(err.message);
  }
  await loadDashboard();
}

let residentesCache = [];

function poblarResidentes(lista) {
  const select = $("hist-residente");
  const ids = lista.map((r) => String(r.id)).join(",");
  const previos = residentesCache.map((r) => String(r.id)).join(",");
  if (ids === previos) return;

  residentesCache = lista;
  const seleccionado = select.value;
  select.replaceChildren(new Option("Selecciona un residente", ""));
  [...lista]
    .sort((a, b) => a.nombre.localeCompare(b.nombre, "es"))
    .forEach((r) => {
      // Option(texto, valor) asigna texto plano: no interpreta HTML.
      select.appendChild(new Option(`${r.nombre} · ${r.codigoUnidad}`, String(r.id)));
    });
  select.value = seleccionado;
}

async function consultarHistorialResidente(event) {
  event.preventDefault();
  const id = $("hist-residente").value;
  if (!id) {
    $("hist-msg").textContent = "Selecciona un residente.";
    return;
  }

  const qs = new URLSearchParams();
  if ($("hist-desde").value) qs.set("desde", $("hist-desde").value);
  if ($("hist-hasta").value) qs.set("hasta", $("hist-hasta").value);

  $("hist-msg").textContent = "Consultando...";
  try {
    const lista = await apiJson(`/api/accesos/historial/residente/${encodeURIComponent(id)}?${qs}`);
    renderHistorial("hist-body", "hist-msg", lista);
  } catch (err) {
    $("hist-body").replaceChildren();
    $("hist-msg").textContent = err.message;
  }
}

async function loadDashboard() {
  const statusMsg = $("status-msg");
  const tbody = $("records-body");
  statusMsg.textContent = "Cargando datos...";

  try {
    const [accesosRes, invitacionesRes, residentesRes, unidadesRes] = await Promise.allSettled([
      apiJson("/api/accesos"),
      apiJson("/api/invitaciones"),
      apiJson("/api/residentes"),
      apiJson("/api/unidades"),
    ]);

    const toArray = (res) =>
      res.status === "fulfilled" && Array.isArray(res.value) ? res.value : [];

    const accesos = toArray(accesosRes);
    poblarResidentes(toArray(residentesRes));

    $("kpi-accesos").textContent = accesos.length;
    $("kpi-invitaciones").textContent = toArray(invitacionesRes).length;
    $("kpi-residentes").textContent = toArray(residentesRes).length;
    $("kpi-unidades").textContent = toArray(unidadesRes).length;

    tbody.replaceChildren();

    if (accesos.length === 0) {
      statusMsg.textContent = "Sesión activa. No hay registros recientes por el momento.";
      return;
    }

    statusMsg.textContent = `Mostrando ${Math.min(accesos.length, 20)} de ${accesos.length} registros de acceso.`;
    accesos.slice(0, 20).forEach((item) => {
      const empresa = item.empresaVisitante ? ` (${item.empresaVisitante})` : "";

      const salida = item.fechaSalida
        ? fmt(item.fechaSalida)
        : (() => {
            const wrap = document.createElement("div");
            wrap.className = "row-actions";
            wrap.append(
              pill("Dentro", "dentro"),
              button("Registrar salida", "btn-outline btn-sm", () => registrarSalida(item.id))
            );
            return wrap;
          })();

      const tr = document.createElement("tr");
      tr.append(
        cell(item.id),
        cell(`${item.nombreVisitante || "—"}${empresa}`),
        cell(item.tipoVisita),
        cell(item.codigoUnidad || item.unidadId),
        cell(fmt(item.fechaEntrada)),
        cell(salida)
      );
      tbody.appendChild(tr);
    });
  } catch (err) {
    statusMsg.textContent = err.message;
  }
}

/* ---------- Escáner de QR ---------- */

const DUP_WINDOW_MS = 12000; // un QR frente a la cámara no debe registrarse dos veces seguidas
let html5Qr = null;
let scanBusy = false;
let lastScan = { texto: null, t: 0 };

function showScanResult(kind, titulo, detalle) {
  const box = $("scan-result");
  box.hidden = false;
  box.className = `scan-result ${kind}`;
  const strong = document.createElement("strong");
  strong.textContent = titulo;
  const span = document.createElement("span");
  span.textContent = detalle;
  box.replaceChildren(strong, span);
}

async function procesarEscaneo(texto, { manual = false } = {}) {
  const codigo = (texto || "").trim();
  if (!codigo || scanBusy) return;

  if (!manual && codigo === lastScan.texto && Date.now() - lastScan.t < DUP_WINDOW_MS) return;
  lastScan = { texto: codigo, t: Date.now() };
  scanBusy = true;

  try {
    const data = await apiJson("/api/accesos/escanear", {
      method: "POST",
      body: JSON.stringify({ codigoQr: codigo }),
    });

    const reg = data.registro;
    const esSalida = data.accion === "SALIDA";
    const quien = data.tipoQr === "RESIDENTE" ? "Residente" : "Visitante";
    showScanResult(
      "ok",
      `${esSalida ? "Salida" : "Entrada"} registrada`,
      `${quien}: ${reg.nombreVisitante} · Unidad ${reg.codigoUnidad} · ${fmt(
        esSalida ? reg.fechaSalida : reg.fechaEntrada
      )}`
    );
    loadDashboard();
  } catch (err) {
    showScanResult("error", "No se pudo registrar", err.message);
  } finally {
    scanBusy = false;
  }
}

async function startScanner() {
  if (typeof Html5Qrcode === "undefined") {
    showScanResult(
      "error",
      "Cámara no disponible",
      "No se pudo cargar la librería del lector (¿sin internet?). Usa el campo de texto."
    );
    return;
  }

  show("qr-reader");
  html5Qr = new Html5Qrcode("qr-reader");

  try {
    await html5Qr.start(
      { facingMode: "environment" },
      { fps: 10, qrbox: { width: 240, height: 240 } },
      (texto) => procesarEscaneo(texto),
      () => {}
    );
    show("scan-start-btn", false);
    show("scan-stop-btn");
  } catch (err) {
    html5Qr = null;
    show("qr-reader", false);
    showScanResult(
      "error",
      "No se pudo abrir la cámara",
      "Revisa los permisos del navegador. La cámara solo funciona en https:// o en localhost."
    );
  }
}

async function stopScanner() {
  if (html5Qr) {
    try {
      await html5Qr.stop();
      html5Qr.clear();
    } catch (_) {
      /* ya estaba detenido */
    }
    html5Qr = null;
  }
  show("qr-reader", false);
  show("scan-stop-btn", false);
  show("scan-start-btn");
}

function initStaffView() {
  show("scanner-card");
  show("staff-kpis");
  show("staff-records");
  show("staff-history");
  show("staff-report");

  // Rango por defecto del historial: últimos 30 días (fecha local en formato AAAA-MM-DD)
  const hoy = new Date();
  const haceUnMes = new Date(hoy.getTime() - 30 * 24 * 3600 * 1000);
  $("hist-hasta").value = hoy.toLocaleDateString("sv-SE");
  $("hist-desde").value = haceUnMes.toLocaleDateString("sv-SE");
  $("hist-form").addEventListener("submit", consultarHistorialResidente);

  $("scan-start-btn").addEventListener("click", startScanner);
  $("scan-stop-btn").addEventListener("click", stopScanner);
  $("scan-form").addEventListener("submit", async (event) => {
    event.preventDefault();
    const input = $("scan-input");
    await procesarEscaneo(input.value, { manual: true });
    input.value = "";
    input.focus();
  });

  $("refresh-btn").addEventListener("click", loadDashboard);
  loadDashboard();

  $("btnDescargarReportePdf")?.addEventListener("click", async () => {
    const periodo = $("periodoReportePdf")?.value || "diario";
    try {
      const res = await api(`/api/accesos/reporte.pdf?periodo=${encodeURIComponent(periodo)}`);
      const url = URL.createObjectURL(await res.blob());
      const a = document.createElement("a");
      a.href = url;
      a.download = `reporte-accesos-${periodo}.pdf`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      alert(`No se pudo generar el PDF: ${err.message}`);
    }
  });
}

/* ================= Arranque ================= */

if (esResidente) {
  initResidentView();
} else if (esStaff) {
  initStaffView();
} else {
  alert("Tu usuario no tiene un rol válido para este panel.");
  logout();
}

/* ================= Foto de perfil ================= */

const avatarImg = $("user-avatar");
const changeAvatarBtn = $("change-avatar-btn");
const avatarInput = $("avatar-input");

async function loadAvatar() {
  if (!avatarImg) return;
  try {
    const res = await fetch("/api/usuarios/mi-foto", {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (!res.ok) {
      avatarImg.style.display = "none";
      return;
    }
    avatarImg.src = URL.createObjectURL(await res.blob());
    avatarImg.style.display = "inline-block";
  } catch (_) {
    avatarImg.style.display = "none";
  }
}

if (changeAvatarBtn && avatarInput) {
  changeAvatarBtn.addEventListener("click", () => avatarInput.click());

  avatarInput.addEventListener("change", async () => {
    const file = avatarInput.files?.[0];
    if (!file) return;

    const formData = new FormData();
    formData.append("archivo", file);

    try {
      await api("/api/usuarios/mi-foto", { method: "POST", body: formData });
      await loadAvatar();
    } catch (err) {
      alert(err.message || "No se pudo subir la foto de perfil.");
    } finally {
      avatarInput.value = "";
    }
  });
}

loadAvatar();
