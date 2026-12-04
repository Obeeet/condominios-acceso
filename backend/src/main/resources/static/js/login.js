const API_BASE = "http://localhost:8088";
const form = document.getElementById("login-form");
const errorBox = document.getElementById("error-box");
const submitBtn = document.getElementById("submit-btn");

function showError(msg) {
  errorBox.textContent = msg;
  errorBox.hidden = false;
}

function clearError() {
  errorBox.textContent = "";
  errorBox.hidden = true;
}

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
      return;
    }

    if (!data.token) {
      showError("El servidor no devolvió un token válido.");
      return;
    }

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
  } catch (err) {
    showError("No fue posible conectar con el servidor.");
  } finally {
    submitBtn.disabled = false;
    submitBtn.textContent = "Entrar al panel";
  }
});