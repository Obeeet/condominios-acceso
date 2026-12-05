const params = new URLSearchParams(window.location.search);
const codigoResidente = params.get("r");
let codigoVisita = params.get("v");

const $ = (id) => document.getElementById(id);
const TERMINALES = ["USADA", "RECHAZADA", "VENCIDA", "CANCELADA"];

let timer = null;
let qrCargado = false;

function showError(msg) {
  $("error-box").textContent = msg;
  $("error-box").hidden = false;
}

function clearError() {
  $("error-box").textContent = "";
  $("error-box").hidden = true;
}

const readJson = (res) => res.json().catch(() => ({}));

/* ---------- 1. Validar el QR del residente ---------- */

async function init() {
  if (codigoVisita) {
    mostrarEstado();
    return;
  }

  if (!codigoResidente) {
    $("visita-subtitulo").textContent = "Este enlace no es válido.";
    showError("Escanea de nuevo el código QR del residente al que visitas.");
    return;
  }

  try {
    const res = await fetch(`/api/publico/residentes/${encodeURIComponent(codigoResidente)}`);
    const data = await readJson(res);
    if (!res.ok) throw new Error(data.message || "Código QR no válido.");

    $("visita-subtitulo").textContent = `Visitas a ${data.nombreResidente} · Unidad ${data.codigoUnidad}`;
    $("visita-form").hidden = false;
  } catch (err) {
    $("visita-subtitulo").textContent = "No pudimos validar el código.";
    showError(err.message);
  }
}

/* ---------- 2. Enviar la solicitud ---------- */

$("visita-form").addEventListener("submit", async (event) => {
  event.preventDefault();
  clearError();

  const nombre = $("nombre").value.trim();
  if (!nombre) {
    showError("Escribe tu nombre.");
    return;
  }

  const opcional = (id) => $(id).value.trim() || null;
  const submitBtn = $("submit-btn");
  submitBtn.disabled = true;
  submitBtn.textContent = "Enviando...";

  try {
    const res = await fetch("/api/publico/visitas", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        codigoResidente,
        nombreVisitante: nombre,
        tipoVisita: $("tipo").value,
        telefonoVisitante: opcional("telefono"),
        correoVisitante: opcional("correo"),
        empresaVisitante: opcional("empresa"),
        identificacionVisitante: opcional("identificacion"),
        motivo: opcional("motivo"),
      }),
    });
    const data = await readJson(res);
    if (!res.ok) throw new Error(data.message || "No se pudo enviar tu solicitud.");

    codigoVisita = data.codigoQr;
    // Con ?v=... la página sobrevive a recargas y se puede reabrir luego.
    const url = new URL(window.location.href);
    url.searchParams.set("v", codigoVisita);
    history.replaceState(null, "", url);

    mostrarEstado();
  } catch (err) {
    showError(err.message);
  } finally {
    submitBtn.disabled = false;
    submitBtn.textContent = "Anunciar mi visita";
  }
});

/* ---------- 3. Esperar aprobación y mostrar el QR propio ---------- */

function mostrarEstado() {
  clearError();
  $("visita-form").hidden = true;
  $("estado-view").hidden = false;
  refrescarEstado();
  timer = setInterval(refrescarEstado, 5000);
}

function detener() {
  if (timer) clearInterval(timer);
  timer = null;
}

function pintar(d) {
  const titulo = $("estado-titulo");
  const detalle = $("estado-detalle");
  const qr = $("visita-qr");

  $("visita-subtitulo").textContent = `Visitas a ${d.nombreResidente} · Unidad ${d.codigoUnidad}`;

  switch (d.estado) {
    case "PENDIENTE_APROBACION":
      titulo.textContent = "Esperando aprobación";
      detalle.textContent = `Avisamos a ${d.nombreResidente}. Mantén esta pantalla abierta: se actualiza sola.`;
      qr.hidden = true;
      break;

    case "ACTIVA":
      titulo.textContent = "¡Visita aprobada!";
      detalle.textContent = `Muestra este código al guardia en la entrada. Válido hasta ${new Date(
        d.vigenciaFin
      ).toLocaleString("es-MX", { dateStyle: "short", timeStyle: "short" })}.`;
      if (!qrCargado) {
        qr.src = `/api/publico/visitas/${encodeURIComponent(codigoVisita)}/qr?t=${Date.now()}`;
        qrCargado = true;
      }
      qr.hidden = false;
      break;

    case "USADA":
      titulo.textContent = "Ingreso registrado";
      detalle.textContent = "Ya registramos tu entrada. ¡Bienvenido!";
      qr.hidden = true;
      break;

    case "RECHAZADA":
      titulo.textContent = "Visita no aprobada";
      detalle.textContent = `${d.nombreResidente} no aprobó esta visita. Comunícate con el residente.`;
      qr.hidden = true;
      break;

    case "VENCIDA":
      titulo.textContent = "Tu pase venció";
      detalle.textContent = "Escanea de nuevo el código del residente para solicitar otro.";
      qr.hidden = true;
      break;

    default:
      titulo.textContent = "Solicitud cancelada";
      detalle.textContent = "Esta solicitud ya no está disponible.";
      qr.hidden = true;
  }

  if (TERMINALES.includes(d.estado)) detener();
}

async function refrescarEstado() {
  try {
    const res = await fetch(`/api/publico/visitas/${encodeURIComponent(codigoVisita)}`);
    const data = await readJson(res);

    if (!res.ok) {
      detener();
      $("estado-titulo").textContent = "No encontramos tu solicitud";
      $("estado-detalle").textContent = data.message || "Vuelve a escanear el código del residente.";
      return;
    }
    pintar(data);
  } catch (_) {
    /* sin red momentánea: se reintenta en el siguiente ciclo */
  }
}

init();
