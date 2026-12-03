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
if (savedUser?.nombre) {
  document.getElementById("user-info").textContent =
    `${savedUser.nombre} (${savedUser.rol || "USUARIO"})`;
}

async function apiGet(path) {
  const response = await fetch(path, {
    headers: {
      Authorization: `Bearer ${token}`,
      "Content-Type": "application/json",
    },
  });

  if (response.status === 401 || response.status === 403) {
    logout();
    return null;
  }

  if (!response.ok) {
    throw new Error(`Error ${response.status} en ${path}`);
  }

  return response.json();
}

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

document.getElementById("refresh-btn").addEventListener("click", loadDashboard);
loadDashboard();

document.getElementById("btnDescargarReportePdf")?.addEventListener("click", async () => {
  const periodo = document.getElementById("periodoReportePdf")?.value || "diario";
  const jwt = localStorage.getItem("condominio_jwt");

  const res = await fetch(`/api/accesos/reporte.pdf?periodo=${encodeURIComponent(periodo)}`, {
    headers: { Authorization: `Bearer ${jwt}` },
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