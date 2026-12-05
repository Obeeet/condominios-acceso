import http from "k6/http";
import { check, group, sleep } from "k6";
import { Trend, Rate } from "k6/metrics";

const BASE_URL = __ENV.BASE_URL || "http://localhost:8080";
const PASSWORD = __ENV.SEED_PASSWORD;

if (!PASSWORD) {
  throw new Error("Debes pasar SEED_PASSWORD en el entorno al ejecutar k6.");
}

const loginDuration = new Trend("login_duration_ms", true);
const accesosDuration = new Trend("accesos_duration_ms", true);
const paquetesDuration = new Trend("paquetes_duration_ms", true);
const loginSuccessRate = new Rate("login_success_rate");

const USERS = [
  { correo: "guardia1@condominio.local", rol: "GUARDIA" },
  { correo: "guardia2@condominio.local", rol: "GUARDIA" },
  { correo: "guardia3@condominio.local", rol: "GUARDIA" },
  { correo: "residente1@condominio.local", rol: "RESIDENTE" },
  { correo: "residente2@condominio.local", rol: "RESIDENTE" },
  { correo: "residente3@condominio.local", rol: "RESIDENTE" },
  { correo: "residente4@condominio.local", rol: "RESIDENTE" },
  { correo: "admin2@condominio.local", rol: "ADMIN" },
];

export const options = {
  stages: [
    { duration: "10s", target: 5 },   // Calentamiento suave
    { duration: "20s", target: 15 },  // Carga sostenida
    { duration: "10s", target: 0 },   // Enfriamiento
  ],
  thresholds: {
    http_req_failed: ["rate<0.05"],
    login_duration_ms: ["p(95)<1200"],
    accesos_duration_ms: ["p(95)<400"],
    paquetes_duration_ms: ["p(95)<400"],
    checks: ["rate>0.95"],
  },
};

export default function () {
  const user = USERS[(__VU + __ITER) % USERS.length];
  let token = null;

  group("Autenticación JWT", () => {
    const res = http.post(
      `${BASE_URL}/api/auth/login`,
      JSON.stringify({ correo: user.correo, password: PASSWORD }),
      {
        headers: { "Content-Type": "application/json" },
        tags: { endpoint: "login" },
      }
    );

    loginDuration.add(res.timings.duration);

    const ok = check(res, {
      "login status 200": (r) => r.status === 200,
      "login devuelve token": (r) => Boolean(r.json("token")),
      "login devuelve rol esperado": (r) => r.json("rol") === user.rol,
    });

    loginSuccessRate.add(ok);
    if (ok) {
      token = res.json("token");
    }
  });

  if (token) {
    group("Consulta /api/accesos por rol", () => {
      const expected =
        typeof http.expectedStatuses === "function"
          ? user.rol === "ADMIN" || user.rol === "GUARDIA"
            ? http.expectedStatuses(200)
            : http.expectedStatuses(401, 403)
          : undefined;

      const params = {
        headers: { Authorization: `Bearer ${token}` },
        tags: { endpoint: "accesos" },
      };
      if (expected) {
        params.responseCallback = expected;
      }

      const res = http.get(`${BASE_URL}/api/accesos`, params);
      accesosDuration.add(res.timings.duration);

      if (user.rol === "ADMIN" || user.rol === "GUARDIA") {
        check(res, {
          "accesos 200 para ADMIN/GUARDIA": (r) => r.status === 200,
          "accesos devuelve arreglo": (r) => Array.isArray(r.json()),
        });
      } else {
        check(res, {
          "accesos 403 para RESIDENTE": (r) => r.status === 403,
        });
      }
    });

    group("Consulta /api/paquetes por rol", () => {
      const endpoint = user.rol === "RESIDENTE" ? "/api/paquetes/mios" : "/api/paquetes";
      const res = http.get(`${BASE_URL}${endpoint}`, {
        headers: { Authorization: `Bearer ${token}` },
        tags: { endpoint: "paquetes" },
      });
      paquetesDuration.add(res.timings.duration);

      check(res, {
        "paquetes responde 200": (r) => r.status === 200,
        "paquetes devuelve arreglo": (r) => Array.isArray(r.json()),
      });
    });
  }

  sleep(1);
}
