const $ = (id) => document.getElementById(id);

const token = new URLSearchParams(window.location.search).get("token");
// El token no debe quedarse en la barra de direcciones ni en el historial.
history.replaceState(null, "", window.location.pathname);

function showError(msg) {
  $("error-box").textContent = msg;
  $("error-box").hidden = false;
}

if (!token) {
  $("subtitulo").textContent = "No encontramos el enlace de verificación.";
  showError("Abre el enlace que te enviamos por correo. Si ya venció, solicita uno nuevo desde el inicio de sesión.");
  $("volver").hidden = false;
} else {
  // Se pide un clic: así los escáneres de enlaces de los correos no consumen el token por ti.
  $("confirm-btn").hidden = false;
}

$("confirm-btn").addEventListener("click", async () => {
  const btn = $("confirm-btn");
  btn.disabled = true;
  btn.textContent = "Verificando...";
  $("error-box").hidden = true;

  try {
    const res = await fetch("/api/auth/verificar-correo", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ token }),
    });
    const data = await res.json().catch(() => ({}));

    if (!res.ok) {
      showError(data.message || "No se pudo verificar tu correo.");
      btn.hidden = true;
      $("volver").hidden = false;
      return;
    }

    $("ok-box").textContent = data.message || "Tu correo quedó verificado.";
    $("ok-box").hidden = false;
    $("subtitulo").textContent = "¡Listo!";
    btn.hidden = true;
    $("volver").hidden = false;
  } catch (err) {
    showError("No fue posible conectar con el servidor. Inténtalo de nuevo.");
    btn.disabled = false;
    btn.textContent = "Verificar mi correo";
  }
});
