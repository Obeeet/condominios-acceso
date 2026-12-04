const token = localStorage.getItem("condominio_jwt");

if (!token) {
  window.location.href = "/login";
}

function logout() {
  localStorage.removeItem("condominio_jwt");
  localStorage.removeItem("condominio_user");
  window.location.href = "/login";
}

document.getElementById("logout-btn").addEventListener("click", logout);

const savedUser = JSON.parse(localStorage.getItem("condominio_user") || "null");
const rol = (savedUser?.rol || "").toUpperCase();
const esResidente = rol === "RESIDENTE";

if (savedUser?.nombre) {
  document.getElementById("user-info").textContent =
    `${savedUser.nombre} (${savedUser.rol || "USUARIO"})`;
}

/* ---------- API ---------- */

async function apiGet(path) {
  const response = await fetch(path, {
    headers: {
      Authorization: `Bearer ${token}`,
      "Content-Type": "application/json",
    },
  });

  // Solo 401 = sesión inválida. 403 = falta de permisos, NO cerrar sesión.
  if (response.status === 401) {
    logout();
    return null;
  }

  if (response.status === 403) {
    throw new Error(`Sin permisos para ${path} (403)`);
  }

  if (!response.ok) {
    throw new Error(`Error ${response.status} en ${path}`);
  }

  return response.json();
}

/* ---------- Vista de RESIDENTE ---------- */

let qrObjectUrl = null;

function hideEl(id, closestSelector) {
  const el = document.getElementById(id);
  if (!el) return;
  const target = closestSelector ? el.closest(closestSelector) || el : el;
  target.style.display = "none";
}

function hideAdminWidgets() {
  ["kpi-accesos", "kpi-invitaciones", "kpi-residentes", "kpi-unidades"].forEach(
    (id) => hideEl(id, ".card, .kpi, .kpi-card, .panel")
  );
  hideEl("records-body", "table");
  hideEl("btnDescargarReportePdf");
  hideEl("periodoReportePdf");
  hideEl("refresh-btn");
}

function buildResidentPanel() {
  if (document.getElementById("resident-panel")) return;

  const panel = document.createElement("section");
  panel.id = "resident-panel";
  panel.style.cssText =
    "max-width:420px;margin:24px auto;padding:24px;text-align:center;" +
    "border-radius:16px;background:rgba(255,255,255,0.05);";

  panel.innerHTML = `
    <h2 style="margin-top:0">Mi código QR</h2>
    <p id="qr-msg">Cargando tu código QR...</p>
    <img id="qr-img" alt="Mi código QR de acceso"
         style="display:none;width:100%;max-width:280px;margin:0 auto;
                background:#fff;padding:12px;border-radius:12px;" />
    <div style="margin-top:16px">
      <button id="qr-reload-btn" type="button">Actualizar QR</button>
    </div>
  `;

  (document.querySelector("main") || document.body).appendChild(panel);
  document.getElementById("qr-reload-btn").addEventListener("click", loadMyQr);
}

async function loadMyQr() {
  const msg = document.getElementById("qr-msg");
  const img = document.getElementById("qr-img");
  msg.textContent = "Cargando tu código QR...";
  msg.style.display = "";

  try {
    const res = await fetch("/api/residentes/mi-qr", {
      headers: { Authorization: `Bearer ${token}` },
    });

    if (res.status === 401) {
      logout();
      return;
    }
    if (!res.ok) {
      throw new Error(`No se pudo cargar el QR (HTTP ${res.status})`);
    }

    const blob = await res.blob();
    if (qrObjectUrl) URL.revokeObjectURL(qrObjectUrl);
    qrObjectUrl = URL.createObjectURL(blob);

    img.src = qrObjectUrl;
    img.style.display = "block";
    msg.style.display = "none";
  } catch (err) {
    img.style.display = "none";
    msg.textContent = err.message;
  }
}

function initResidentView() {
  hideAdminWidgets();
  buildResidentPanel();
  const statusMsg = document.getElementById("status-msg");
  if (statusMsg) {
    statusMsg.textContent = `Bienvenido, ${savedUser?.nombre || "residente"}.`;
  }
  loadMyQr();
}

/* ---------- Vista de ADMIN / PORTERÍA ---------- */

async function loadDashboard() {
  const statusMsg = document.getElementById("status-msg");
  const tbody = document.getElementById("records-body");
  statusMsg.textContent = "Cargando datos...";

  try {
    const [accesosRes, invitacionesRes, residentesRes, unidadesRes] =
      await Promise.allSettled([
        apiGet("/api/accesos"),
        apiGet("/api/invitaciones"),
        apiGet("/api/residentes"),
        apiGet("/api/unidades"),
      ]);

    const toArray = (res) =>
      res.status === "fulfilled" && Array.isArray(res.value) ? res.value : [];

    const accesos = toArray(accesosRes);
    const invitaciones = toArray(invitacionesRes);
    const residentes = toArray(residentesRes);
    const unidades = toArray(unidadesRes);

    document.getElementById("kpi-accesos").textContent = accesos.length;
    document.getElementById("kpi-invitaciones").textContent = invitaciones.length;
    document.getElementById("kpi-residentes").textContent = residentes.length;
    document.getElementById("kpi-unidades").textContent = unidades.length;

    tbody.innerHTML = "";

    if (accesos.length === 0) {
      statusMsg.textContent =
        "Sesión activa. No hay registros recientes en /api/accesos por el momento.";
      return;
    }

    statusMsg.textContent = `Mostrando ${accesos.length} registros de acceso.`;
    accesos.slice(0, 20).forEach((item) => {
      const visitante = item.nombreVisitante || item.visitanteNombre || "—";
      const empresa = item.empresaVisitante ? ` (${item.empresaVisitante})` : "";
      const unidad =
        item.unidadCodigo || item.unidadNumero || item.unidadId || item.unidad?.id || "—";
      const estado = item.estado || (item.horaSalida ? "Finalizado" : "Dentro");
      const horario = item.horaEntrada || item.fechaEntrada || item.createdAt || "—";

      const tr = document.createElement("tr");
      tr.innerHTML = `
        <td>${item.id ?? "—"}</td>
        <td>${visitante}${empresa}</td>
        <td>${unidad}</td>
        <td>${estado}</td>
        <td>${horario}</td>
      `;
      tbody.appendChild(tr);
    });
  } catch (err) {
    statusMsg.textContent = err.message;
  }
}

/* ---------- Arranque ---------- */

if (esResidente) {
  initResidentView();
} else {
  document.getElementById("refresh-btn")?.addEventListener("click", loadDashboard);
  loadDashboard();

  document.getElementById("btnDescargarReportePdf")?.addEventListener("click", async () => {
    const periodo = document.getElementById("periodoReportePdf")?.value || "diario";

    const res = await fetch(`/api/accesos/reporte.pdf?periodo=${encodeURIComponent(periodo)}`, {
      headers: { Authorization: `Bearer ${token}` },
    });

    if (!res.ok) {
      alert(`No se pudo generar el PDF (HTTP ${res.status})`);
      return;
    }

    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `reporte-accesos-${periodo}.pdf`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  });
}

const avatarImg = document.getElementById("user-avatar");
const changeAvatarBtn = document.getElementById("change-avatar-btn");
const avatarInput = document.getElementById("avatar-input");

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
    const url = URL.createObjectURL(await res.blob());
    avatarImg.src = url;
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
      const res = await fetch("/api/usuarios/mi-foto", {
        method: "POST",
        headers: { Authorization: `Bearer ${token}` },
        body: formData,
      });
      if (!res.ok) {
        const err = await res.json().catch(() => ({}));
        alert(err.message || "No se pudo subir la foto de perfil.");
        return;
      }
      await loadAvatar();
    } finally {
      avatarInput.value = "";
    }
  });
}

loadAvatar();