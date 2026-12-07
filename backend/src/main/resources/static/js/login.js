const form = document.getElementById("login-form");
const errorBox = document.getElementById("error-box");
const submitBtn = document.getElementById("submit-btn");
const resendBox = document.getElementById("resend-box");
const resendBtn = document.getElementById("resend-btn");
const resendMsg = document.getElementById("resend-msg");

function guardarSesionYEntrar(data) {
  localStorage.setItem("condominio_jwt", data.token);
  localStorage.setItem(
    "condominio_user",
    JSON.stringify({
      usuarioId: data.usuarioId,
      nombre: data.nombre,
      correo: data.correo,
      rol: String(data.rol || "").toUpperCase(),
    })
  );
  window.location.href = "/dashboard";
}

function showError(msg) {
  errorBox.textContent = msg;
  errorBox.hidden = false;
}

function clearError() {
  errorBox.textContent = "";
  errorBox.hidden = true;
  resendBox.hidden = true;
  resendMsg.hidden = true;
}

// 403 en el login = contraseña correcta pero correo sin verificar
resendBtn.addEventListener("click", async () => {
  const correo = document.getElementById("identifier").value.trim().toLowerCase();
  if (!correo) {
    showError("Escribe tu correo para reenviar el enlace.");
    return;
  }

  resendBtn.disabled = true;
  try {
    const res = await fetch("/api/auth/reenviar-verificacion", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ correo }),
    });
    const data = await res.json().catch(() => ({}));
    resendMsg.textContent = data.message || "No se pudo reenviar el enlace.";
  } catch (err) {
    resendMsg.textContent = "No fue posible conectar con el servidor.";
  } finally {
    resendMsg.hidden = false;
    resendBtn.disabled = false;
  }
});

form.addEventListener("submit", async (event) => {
  event.preventDefault();
  clearError();

  const correo = document.getElementById("identifier").value.trim().toLowerCase();
  const password = document.getElementById("password").value;

  if (!correo || !password) {
    showError("Completa tu correo y contraseña.");
    return;
  }

  submitBtn.disabled = true;
  submitBtn.textContent = "Verificando...";

  try {
    const response = await fetch("/api/auth/login", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ correo, password }),
    });

    const data = await response.json().catch(() => ({}));

    if (!response.ok) {
      showError(data.message || "Credenciales inválidas o usuario inactivo.");
      resendBox.hidden = response.status !== 403;
      return;
    }

    if (!data.token) {
      showError("El servidor no devolvió un token válido.");
      return;
    }

    guardarSesionYEntrar(data);
  } catch (err) {
    showError("No fue posible conectar con el servidor.");
  } finally {
    submitBtn.disabled = false;
    submitBtn.textContent = "Entrar al panel";
  }
});

/* ================= Continuar con Google (solo cuentas ya registradas) ================= */

const googleBox = document.getElementById("google-box");

function cargarScriptGoogle() {
  return new Promise((resolve, reject) => {
    const script = document.createElement("script");
    script.src = "https://accounts.google.com/gsi/client";
    script.async = true;
    script.defer = true;
    script.onload = resolve;
    script.onerror = reject;
    document.head.appendChild(script);
  });
}

async function alRecibirCredencialGoogle(respuesta) {
  clearError();
  try {
    const response = await fetch("/api/auth/google", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ credential: respuesta.credential }),
    });
    const data = await response.json().catch(() => ({}));

    if (!response.ok || !data.token) {
      showError(data.message || "No se pudo iniciar sesión con Google.");
      return;
    }
    guardarSesionYEntrar(data);
  } catch (err) {
    showError("No fue posible conectar con el servidor.");
  }
}

async function iniciarGoogle() {
  try {
    const cfg = await (await fetch("/api/auth/config")).json();
    if (!cfg.googleClientId) return; // función no configurada: el botón no se muestra

    await cargarScriptGoogle();
    googleBox.hidden = false;

    google.accounts.id.initialize({
      client_id: cfg.googleClientId,
      callback: alRecibirCredencialGoogle,
      auto_select: false,
    });
    google.accounts.id.renderButton(document.getElementById("google-btn"), {
      type: "standard",
      theme: "filled_black",
      size: "large",
      text: "continue_with",
      shape: "rectangular",
      logo_alignment: "left",
      locale: "es",
      width: Math.min(400, Math.max(200, googleBox.clientWidth)),
    });
  } catch (err) {
    googleBox.hidden = true; // sin internet o script bloqueado: queda el login normal
  }
}

iniciarGoogle();
