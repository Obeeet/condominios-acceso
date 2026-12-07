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
const esAdmin = rol === "ADMIN";
const esStaff = esAdmin || rol === "GUARDIA";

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

function toLocalInputValue(date) {
  const pad = (n) => String(n).padStart(2, "0");
  return (
    date.getFullYear() +
    "-" +
    pad(date.getMonth() + 1) +
    "-" +
    pad(date.getDate()) +
    "T" +
    pad(date.getHours()) +
    ":" +
    pad(date.getMinutes())
  );
}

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

const ESTADOS_PAQUETE = {
  EN_CASETA: ["En caseta", "pendiente"],
  ENTREGADO: ["Entregado", "activa"],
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

/* ================= Modal Vista Previa (QR / Fotos) ================= */

let modalObjectUrl = null;

function cerrarModal() {
  show("preview-modal", false);
  const img = $("modal-img");
  if (img) img.removeAttribute("src");
  if (modalObjectUrl) {
    URL.revokeObjectURL(modalObjectUrl);
    modalObjectUrl = null;
  }
}

async function abrirImagenModal(titulo, subtitulo, endpoint) {
  try {
    const res = await api(endpoint);
    const blob = await res.blob();
    if (modalObjectUrl) URL.revokeObjectURL(modalObjectUrl);
    modalObjectUrl = URL.createObjectURL(blob);
    $("modal-title").textContent = titulo;
    $("modal-subtitle").textContent = subtitulo || "";
    $("modal-img").src = modalObjectUrl;
    show("preview-modal", true);
  } catch (err) {
    alert(err.message);
  }
}

$("modal-close-btn")?.addEventListener("click", cerrarModal);
$("preview-modal")?.addEventListener("click", (event) => {
  if (event.target === $("preview-modal")) cerrarModal();
});
document.addEventListener("keydown", (event) => {
  if (event.key === "Escape") cerrarModal();
});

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

function prellenarVigenciasInvitacion() {
  const ahora = new Date();
  const enOchoHoras = new Date(ahora.getTime() + 8 * 3600 * 1000);
  if ($("res-inv-inicio")) $("res-inv-inicio").value = toLocalInputValue(ahora);
  if ($("res-inv-fin")) $("res-inv-fin").value = toLocalInputValue(enOchoHoras);
}

async function crearInvitacionResidente(event) {
  event.preventDefault();
  const feedback = $("res-inv-feedback");
  const btn = $("res-inv-submit");
  feedback.textContent = "";

  const opcional = (id) => $(id).value.trim() || null;
  btn.disabled = true;
  btn.textContent = "Generando...";

  try {
    const creada = await apiJson("/api/invitaciones", {
      method: "POST",
      body: JSON.stringify({
        nombreVisitante: $("res-inv-nombre").value.trim(),
        tipoVisita: $("res-inv-tipo").value,
        correoVisitante: opcional("res-inv-correo"),
        empresaVisitante: opcional("res-inv-empresa"),
        vigenciaInicio: $("res-inv-inicio").value,
        vigenciaFin: $("res-inv-fin").value,
        motivo: opcional("res-inv-motivo"),
      }),
    });

    $("res-inv-form").reset();
    prellenarVigenciasInvitacion();
    feedback.textContent = `Invitación creada (${creada.codigoQr}).`;
    await loadMisInvitaciones();
  } catch (err) {
    feedback.textContent = err.message;
  } finally {
    btn.disabled = false;
    btn.textContent = "Generar invitación QR";
  }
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
        acciones.append(
          button("Ver QR", "btn-outline btn-sm", () =>
            abrirImagenModal(
              `QR de acceso · ${inv.nombreVisitante}`,
              `Código: ${inv.codigoQr} · Válido hasta ${fmt(inv.vigenciaFin)}`,
              `/api/invitaciones/${inv.id}/qr`
            )
          ),
          button("Cancelar", "btn-danger", () => decidirSolicitud(inv.id, "cancelar"))
        );
      }
      if (inv.evidenciaArchivo) {
        acciones.append(
          button("Ver foto", "btn-outline btn-sm", () =>
            abrirImagenModal(
              `Evidencia en caseta · ${inv.nombreVisitante}`,
              `${inv.tipoVisita}${empresa}`,
              `/api/invitaciones/${inv.id}/evidencia`
            )
          )
        );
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

async function loadMisPaquetes() {
  const body = $("res-paq-body");
  const msg = $("res-paq-msg");
  try {
    const lista = await apiJson("/api/paquetes/mios");
    body.replaceChildren();
    msg.textContent = lista.length
      ? `${lista.length} paquete(s) registrados para tu unidad.`
      : "No tienes paquetes registrados.";

    lista.forEach((p) => {
      const [etiqueta, clase] = ESTADOS_PAQUETE[p.estado] || [p.estado, ""];
      const guia = p.codigoRastreo ? ` · Guía ${p.codigoRastreo}` : "";
      const entregaTxt = p.fechaEntrega
        ? `${fmt(p.fechaEntrega)}${p.recibidoPor ? ` (${p.recibidoPor})` : ""}`
        : "Por recoger en caseta";

      const fotoCell = p.fotoArchivo
        ? button("Ver foto", "btn-outline btn-sm", () =>
            abrirImagenModal(`Paquete · ${p.empresa}`, p.descripcion, `/api/paquetes/${p.id}/foto`)
          )
        : "Sin foto";

      const tr = document.createElement("tr");
      tr.append(
        cell(`${p.empresa}${guia}`),
        cell(p.descripcion),
        cell(pill(etiqueta, clase)),
        cell(fmt(p.fechaRecepcion)),
        cell(entregaTxt),
        cell(fotoCell)
      );
      body.appendChild(tr);
    });
  } catch (err) {
    msg.textContent = err.message;
  }
}

function initResidentView() {
  show("resident-view");
  prellenarVigenciasInvitacion();
  $("res-inv-form").addEventListener("submit", crearInvitacionResidente);
  $("qr-reload-btn").addEventListener("click", loadMyQr);
  $("qr-renew-btn").addEventListener("click", renovarMiQr);
  $("inv-reload-btn").addEventListener("click", loadMisInvitaciones);
  $("res-paq-reload-btn").addEventListener("click", loadMisPaquetes);
  loadMyQr();
  loadMisInvitaciones();
  loadMisPaquetes();
  loadMiHistorial();
  // Las solicitudes de visitantes, paquetes y movimientos llegan solos: refrescamos cada 15 s.
  setInterval(() => {
    loadMisInvitaciones();
    loadMisPaquetes();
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
let unidadesCache = [];
let accesoEvidenciaTargetId = null;

function poblarSelectUnidades(selectId, lista) {
  const select = $(selectId);
  if (!select) return;
  const seleccionado = select.value;
  select.replaceChildren(new Option("Selecciona una unidad", ""));
  [...lista]
    .filter((u) => u.activa !== false)
    .sort((a, b) => a.codigo.localeCompare(b.codigo, "es"))
    .forEach((u) => {
      const desc = u.torreOCalle ? `${u.codigo} · ${u.torreOCalle}` : u.codigo;
      select.appendChild(new Option(desc, String(u.id)));
    });
  select.value = seleccionado;
}

function poblarUnidades(lista) {
  const ids = lista.map((u) => `${u.id}:${u.activa}`).join(",");
  const previos = unidadesCache.map((u) => `${u.id}:${u.activa}`).join(",");
  if (ids === previos) return;
  unidadesCache = lista;
  poblarSelectUnidades("caseta-unidad", lista);
  poblarSelectUnidades("paq-unidad", lista);
  poblarSelectUnidades("adm-res-unidad", lista);
}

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

function renderCasetaInvitaciones(invitaciones) {
  const body = $("caseta-inv-body");
  const msg = $("caseta-list-msg");
  body.replaceChildren();

  if (!invitaciones.length) {
    msg.textContent = "No hay solicitudes o invitaciones registradas.";
    return;
  }

  msg.textContent = `Mostrando ${Math.min(invitaciones.length, 20)} de ${invitaciones.length} solicitudes/invitaciones.`;

  invitaciones.slice(0, 20).forEach((inv) => {
    const [etiqueta, clase] = ESTADOS[inv.estado] || [inv.estado, ""];
    const empresa = inv.empresaVisitante ? ` (${inv.empresaVisitante})` : "";

    const acciones = document.createElement("div");
    acciones.className = "row-actions";

    if (inv.estado === "ACTIVA") {
      acciones.append(
        button("Registrar entrada", "btn-primary btn-sm", async () => {
          try {
            await apiJson("/api/accesos/validar-qr", {
              method: "POST",
              body: JSON.stringify({ codigoQr: inv.codigoQr }),
            });
            await loadDashboard();
          } catch (err) {
            alert(err.message);
          }
        })
      );
    }

    if (inv.evidenciaArchivo) {
      acciones.append(
        button("Ver foto", "btn-outline btn-sm", () =>
          abrirImagenModal(
            `Evidencia · ${inv.nombreVisitante}`,
            `Unidad ${inv.codigoUnidad}`,
            `/api/invitaciones/${inv.id}/evidencia`
          )
        )
      );
    }

    const tr = document.createElement("tr");
    tr.append(
      cell(inv.codigoUnidad),
      cell(`${inv.nombreVisitante}${empresa}`),
      cell(inv.tipoVisita),
      cell(pill(etiqueta, clase)),
      cell(acciones)
    );
    body.appendChild(tr);
  });
}

async function registrarEnCaseta(event) {
  event.preventDefault();
  const feedback = $("caseta-feedback");
  const btn = $("caseta-submit");
  const unidadId = Number($("caseta-unidad").value);
  if (!unidadId) {
    feedback.textContent = "Selecciona una unidad destino.";
    return;
  }

  const modo = $("caseta-modo").value;
  const foto = $("caseta-foto").files?.[0];
  const opcional = (id) => $(id).value.trim() || null;

  btn.disabled = true;
  btn.textContent = "Registrando...";
  feedback.textContent = "";

  try {
    if (modo === "SOLICITUD") {
      const solicitud = await apiJson("/api/invitaciones/solicitud-caseta", {
        method: "POST",
        body: JSON.stringify({
          unidadId,
          nombreVisitante: $("caseta-nombre").value.trim(),
          empresaVisitante: opcional("caseta-empresa"),
          tipoVisita: $("caseta-tipo").value,
          motivo: opcional("caseta-motivo"),
        }),
      });
      if (foto) {
        const fd = new FormData();
        fd.append("archivo", foto);
        await api(`/api/invitaciones/${solicitud.id}/evidencia`, { method: "POST", body: fd });
      }
      feedback.textContent = `Solicitud #${solicitud.id} enviada al residente (${solicitud.codigoUnidad}).`;
    } else {
      const acceso = await apiJson("/api/accesos/entrada-manual", {
        method: "POST",
        body: JSON.stringify({
          unidadId,
          nombreVisitante: $("caseta-nombre").value.trim(),
          empresaVisitante: opcional("caseta-empresa"),
          tipoVisita: $("caseta-tipo").value,
          observaciones: opcional("caseta-motivo"),
        }),
      });
      if (foto) {
        const fd = new FormData();
        fd.append("archivo", foto);
        await api(`/api/accesos/${acceso.id}/evidencia`, { method: "POST", body: fd });
      }
      feedback.textContent = `Entrada manual #${acceso.id} registrada para ${acceso.codigoUnidad}.`;
    }

    $("caseta-form").reset();
    await loadDashboard();
  } catch (err) {
    feedback.textContent = err.message;
  } finally {
    btn.disabled = false;
    btn.textContent = "Registrar en caseta";
  }
}

async function loadPaquetesStaff() {
  const body = $("paq-body");
  const msg = $("paq-msg");
  const estado = $("paq-filtro-estado")?.value || "";
  const qs = estado ? `?estado=${encodeURIComponent(estado)}` : "";

  try {
    const lista = await apiJson(`/api/paquetes${qs}`);
    body.replaceChildren();
    msg.textContent = lista.length
      ? `Mostrando ${lista.length} paquete(s).`
      : "No hay paquetes registrados con este filtro.";

    lista.forEach((p) => {
      const [etiqueta, clase] = ESTADOS_PAQUETE[p.estado] || [p.estado, ""];
      const guia = p.codigoRastreo ? ` · ${p.codigoRastreo}` : "";
      const entregaTxt = p.fechaEntrega
        ? `${fmt(p.fechaEntrega)}${p.recibidoPor ? ` (${p.recibidoPor})` : ""}`
        : "Pendiente";

      const acciones = document.createElement("div");
      acciones.className = "row-actions";

      if (p.estado === "EN_CASETA") {
        acciones.append(
          button("Entregar", "btn-primary btn-sm", async () => {
            const recibidoPor = prompt("Nombre de quien recibe el paquete:");
            if (!recibidoPor || !recibidoPor.trim()) return;
            const comprobante = prompt("Nota o comprobante de entrega (opcional):") || "";
            try {
              await apiJson(`/api/paquetes/${p.id}/entregar`, {
                method: "PATCH",
                body: JSON.stringify({
                  recibidoPor: recibidoPor.trim(),
                  comprobanteEntrega: comprobante.trim() || null,
                }),
              });
              await loadPaquetesStaff();
            } catch (err) {
              alert(err.message);
            }
          })
        );
      }

      if (p.fotoArchivo) {
        acciones.append(
          button("Ver foto", "btn-outline btn-sm", () =>
            abrirImagenModal(
              `Paquete #${p.id} · ${p.codigoUnidad}`,
              `${p.empresa} - ${p.descripcion}`,
              `/api/paquetes/${p.id}/foto`
            )
          )
        );
      }

      const tr = document.createElement("tr");
      tr.append(
        cell(p.id),
        cell(p.codigoUnidad),
        cell(`${p.empresa}${guia}`),
        cell(p.descripcion),
        cell(pill(etiqueta, clase)),
        cell(fmt(p.fechaRecepcion)),
        cell(entregaTxt),
        cell(acciones)
      );
      body.appendChild(tr);
    });
  } catch (err) {
    msg.textContent = err.message;
  }
}

async function registrarPaquete(event) {
  event.preventDefault();
  const feedback = $("paq-feedback");
  const btn = $("paq-submit");
  const unidadId = Number($("paq-unidad").value);
  if (!unidadId) {
    feedback.textContent = "Selecciona una unidad.";
    return;
  }

  const foto = $("paq-foto").files?.[0];
  const opcional = (id) => $(id).value.trim() || null;

  btn.disabled = true;
  btn.textContent = "Guardando...";
  feedback.textContent = "";

  try {
    const creado = await apiJson("/api/paquetes", {
      method: "POST",
      body: JSON.stringify({
        unidadId,
        empresa: $("paq-empresa").value.trim(),
        descripcion: $("paq-descripcion").value.trim(),
        destinatario: opcional("paq-destinatario"),
        codigoRastreo: opcional("paq-rastreo"),
      }),
    });

    if (foto) {
      const fd = new FormData();
      fd.append("archivo", foto);
      await api(`/api/paquetes/${creado.id}/foto`, { method: "POST", body: fd });
    }

    $("paq-form").reset();
    feedback.textContent = `Paquete #${creado.id} registrado para ${creado.codigoUnidad}.`;
    await loadPaquetesStaff();
  } catch (err) {
    feedback.textContent = err.message;
  } finally {
    btn.disabled = false;
    btn.textContent = "Registrar paquete y avisar";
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
    const invitaciones = toArray(invitacionesRes);
    const residentes = toArray(residentesRes);
    const unidades = toArray(unidadesRes);

    poblarResidentes(residentes);
    poblarUnidades(unidades);
    renderCasetaInvitaciones(invitaciones);

    $("kpi-accesos").textContent = accesos.length;
    $("kpi-invitaciones").textContent = invitaciones.length;
    $("kpi-residentes").textContent = residentes.length;
    $("kpi-unidades").textContent = unidades.length;

    tbody.replaceChildren();

    if (accesos.length === 0) {
      statusMsg.textContent = "Sesión activa. No hay registros recientes por el momento.";
      return;
    }

    statusMsg.textContent = `Mostrando ${Math.min(accesos.length, 20)} de ${accesos.length} registros de acceso.`;
    accesos.slice(0, 20).forEach((item) => {
      const empresa = item.empresaVisitante ? ` (${item.empresaVisitante})` : "";

      const evidenciaWrap = document.createElement("div");
      evidenciaWrap.className = "row-actions";
      if (item.evidenciaArchivo) {
        evidenciaWrap.append(
          button("Ver foto", "btn-outline btn-sm", () =>
            abrirImagenModal(
              `Evidencia acceso #${item.id}`,
              `${item.nombreVisitante} · ${item.codigoUnidad}`,
              `/api/accesos/${item.id}/evidencia`
            )
          )
        );
      }
      evidenciaWrap.append(
        button(item.evidenciaArchivo ? "Cambiar" : "Subir foto", "btn-outline btn-sm", () => {
          accesoEvidenciaTargetId = item.id;
          $("acceso-evidencia-input").click();
        })
      );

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
        cell(evidenciaWrap),
        cell(salida)
      );
      tbody.appendChild(tr);
    });
  } catch (err) {
    statusMsg.textContent = err.message;
  }
}

/* ---------- Administración (solo ADMIN) ---------- */

async function loadUsuariosAdmin() {
  const body = $("adm-users-body");
  const msg = $("adm-users-msg");
  if (!body || !msg) return;

  try {
    const usuarios = await apiJson("/api/usuarios");
    body.replaceChildren();
    const pendientes = usuarios.filter((u) => !u.correoVerificado).length;
    msg.textContent = pendientes
      ? `${usuarios.length} usuario(s) registrado(s) · ${pendientes} pendiente(s) de verificar correo.`
      : `${usuarios.length} usuario(s) registrado(s).`;

    usuarios.forEach((u) => {
      const acciones = document.createElement("div");
      acciones.className = "row-actions";

      if (!u.correoVerificado) {
        acciones.append(
          button("Verificar manual", "btn-primary btn-sm", async () => {
            try {
              await api(`/api/usuarios/${u.id}/verificar-correo`, { method: "PATCH" });
              await loadUsuariosAdmin();
            } catch (err) {
              alert(err.message);
            }
          }),
          button("Reenviar enlace", "btn-outline btn-sm", async () => {
            try {
              const res = await apiJson(`/api/usuarios/${u.id}/reenviar-verificacion`, { method: "POST" });
              msg.textContent = res.message || `Enlace de verificación reenviado a ${u.correo}.`;
            } catch (err) {
              alert(err.message);
            }
          })
        );
      }

      const esAdminActual =
        u.id === savedUser?.usuarioId ||
        String(u.correo || "").toLowerCase() === String(savedUser?.correo || "").toLowerCase();

      if (!esAdminActual) {
        acciones.append(
          button(u.activo ? "Desactivar" : "Activar", u.activo ? "btn-danger" : "btn-outline btn-sm", async () => {
            try {
              await api(`/api/usuarios/${u.id}/estado`, {
                method: "PATCH",
                body: JSON.stringify({ activo: !u.activo }),
              });
              await Promise.all([loadUsuariosAdmin(), loadDashboard()]);
            } catch (err) {
              alert(err.message);
            }
          })
        );
      }

      const tr = document.createElement("tr");
      tr.append(
        cell(u.id),
        cell(u.nombre),
        cell(u.correo),
        cell(u.rol),
        cell(u.correoVerificado ? pill("Verificado", "activa") : pill("Pendiente", "pendiente")),
        cell(u.activo ? pill("Activo", "activa") : pill("Inactivo", "cancelada")),
        cell(acciones)
      );
      body.appendChild(tr);
    });
  } catch (err) {
    msg.textContent = err.message;
  }
}

function initAdminForms() {
  show("admin-panel");
  show("btnDescargarReportePaquetesPdf");

  $("admin-reload-btn")?.addEventListener("click", () => {
    loadDashboard();
    loadUsuariosAdmin();
  });

  $("admin-unidad-form")?.addEventListener("submit", async (event) => {
    event.preventDefault();
    const msg = $("adm-uni-msg");
    msg.textContent = "Guardando...";
    try {
      const creada = await apiJson("/api/unidades", {
        method: "POST",
        body: JSON.stringify({
          codigo: $("adm-uni-codigo").value.trim(),
          torreOCalle: $("adm-uni-torre").value.trim() || null,
          numeroOLote: $("adm-uni-numero").value.trim(),
        }),
      });
      $("admin-unidad-form").reset();
      msg.textContent = `Unidad ${creada.codigo} creada.`;
      await loadDashboard();
    } catch (err) {
      msg.textContent = err.message;
    }
  });

  $("admin-residente-form")?.addEventListener("submit", async (event) => {
    event.preventDefault();
    const msg = $("adm-res-msg");
    msg.textContent = "Guardando...";
    try {
      const creado = await apiJson("/api/residentes", {
        method: "POST",
        body: JSON.stringify({
          nombre: $("adm-res-nombre").value.trim(),
          correo: $("adm-res-correo").value.trim(),
          password: $("adm-res-pass").value,
          telefono: $("adm-res-tel").value.trim() || null,
          unidadId: Number($("adm-res-unidad").value),
        }),
      });
      $("admin-residente-form").reset();
      msg.textContent = `Residente ${creado.nombre} (${creado.codigoUnidad}) creado. Puede verificar por correo o desde la tabla inferior.`;
      await Promise.all([loadDashboard(), loadUsuariosAdmin()]);
    } catch (err) {
      msg.textContent = err.message;
    }
  });

  $("admin-staff-form")?.addEventListener("submit", async (event) => {
    event.preventDefault();
    const msg = $("adm-stf-msg");
    msg.textContent = "Guardando...";
    try {
      const creado = await apiJson("/api/usuarios", {
        method: "POST",
        body: JSON.stringify({
          nombre: $("adm-stf-nombre").value.trim(),
          correo: $("adm-stf-correo").value.trim(),
          password: $("adm-stf-pass").value,
          rol: $("adm-stf-rol").value,
        }),
      });
      $("admin-staff-form").reset();
      msg.textContent = `Usuario ${creado.correo} (${creado.rol}) creado. Puede verificar por correo o desde la tabla inferior.`;
      await Promise.all([loadUsuariosAdmin(), loadDashboard()]);
    } catch (err) {
      msg.textContent = err.message;
    }
  });

  $("btnDescargarReportePaquetesPdf")?.addEventListener("click", async () => {
    const periodo = $("periodoReportePdf")?.value || "diario";
    try {
      const res = await api(`/api/paquetes/reporte.pdf?periodo=${encodeURIComponent(periodo)}`);
      const url = URL.createObjectURL(await res.blob());
      const a = document.createElement("a");
      a.href = url;
      a.download = `reporte-paquetes-${periodo}.pdf`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      alert(`No se pudo generar el PDF de paquetes: ${err.message}`);
    }
  });

  loadUsuariosAdmin();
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
  show("staff-caseta");
  show("staff-records");
  show("staff-paquetes");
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

  $("caseta-form").addEventListener("submit", registrarEnCaseta);
  $("caseta-reload-btn").addEventListener("click", loadDashboard);

  $("paq-form").addEventListener("submit", registrarPaquete);
  $("paq-reload-btn").addEventListener("click", loadPaquetesStaff);
  $("paq-filtro-estado").addEventListener("change", loadPaquetesStaff);

  $("acceso-evidencia-input")?.addEventListener("change", async () => {
    const input = $("acceso-evidencia-input");
    const file = input.files?.[0];
    const id = accesoEvidenciaTargetId;
    accesoEvidenciaTargetId = null;
    if (!file || !id) return;

    const fd = new FormData();
    fd.append("archivo", file);
    try {
      await api(`/api/accesos/${id}/evidencia`, { method: "POST", body: fd });
      await loadDashboard();
    } catch (err) {
      alert(err.message);
    } finally {
      input.value = "";
    }
  });

  $("refresh-btn").addEventListener("click", loadDashboard);
  loadDashboard();
  loadPaquetesStaff();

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

  if (esAdmin) {
    initAdminForms();
  }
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
