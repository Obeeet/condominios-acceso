import http from "k6/http";
import { check } from "k6";
import { Counter } from "k6/metrics";

const BASE_URL = __ENV.BASE_URL || "http://localhost:8080";
const PASSWORD = __ENV.SEED_PASSWORD;

if (!PASSWORD) {
  throw new Error("Debes pasar SEED_PASSWORD en el entorno al ejecutar k6.");
}

const qrExitosos = new Counter("qr_validacion_201");
const qrConflictos = new Counter("qr_concurrencia_409");
const qrErrores500 = new Counter("qr_errores_500");

export const options = {
  scenarios: {
    dos_guardias_mismo_qr: {
      executor: "per-vu-iterations",
      vus: 2,
      iterations: 1,
      maxDuration: "15s",
    },
  },
  thresholds: {
    qr_errores_500: ["count==0"],
    qr_validacion_201: ["count==1"],
    qr_concurrencia_409: ["count==1"],
    checks: ["rate==1.0"],
  },
};

function login(correo) {
  const res = http.post(
    `${BASE_URL}/api/auth/login`,
    JSON.stringify({ correo, password: PASSWORD }),
    { headers: { "Content-Type": "application/json" } }
  );
  if (res.status !== 200) {
    throw new Error(`No se pudo autenticar ${correo}: status ${res.status}`);
  }
  return res.json("token");
}

function toLocalIso(date) {
  return date.toISOString().slice(0, 19);
}

export function setup() {
  const tokenResidente = login("residente1@condominio.local");
  const tokenGuardia1 = login("guardia1@condominio.local");
  const tokenGuardia2 = login("guardia2@condominio.local");

  const ahora = new Date();
  const inicio = new Date(ahora.getTime() - 60 * 1000);
  const fin = new Date(ahora.getTime() + 2 * 3600 * 1000);

  const invRes = http.post(
    `${BASE_URL}/api/invitaciones`,
    JSON.stringify({
      nombreVisitante: "Prueba Concurrencia K6",
      tipoVisita: "VISITA",
      vigenciaInicio: toLocalIso(inicio),
      vigenciaFin: toLocalIso(fin),
      motivo: "Test de concurrencia simultánea",
    }),
    {
      headers: {
        "Content-Type": "application/json",
        Authorization: `Bearer ${tokenResidente}`,
      },
    }
  );

  if (invRes.status !== 201) {
    throw new Error(`No se pudo crear invitación para prueba: status ${invRes.status} ${invRes.body}`);
  }

  return {
    codigoQr: invRes.json("codigoQr"),
    tokensGuardias: [tokenGuardia1, tokenGuardia2],
  };
}

export default function (data) {
  const token = data.tokensGuardias[(__VU - 1) % data.tokensGuardias.length];
  const expected =
    typeof http.expectedStatuses === "function"
      ? http.expectedStatuses(201, 409)
      : undefined;

  const params = {
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${token}`,
    },
    tags: { endpoint: "validar-qr-concurrencia" },
  };
  if (expected) {
    params.responseCallback = expected;
  }

  const res = http.post(
    `${BASE_URL}/api/accesos/validar-qr`,
    JSON.stringify({
      codigoQr: data.codigoQr,
      observaciones: `Escaneo paralelo VU ${__VU}`,
    }),
    params
  );

  if (res.status === 201) qrExitosos.add(1);
  else if (res.status === 409) qrConflictos.add(1);
  if (res.status >= 500) qrErrores500.add(1);

  check(res, {
    "respuesta controlada (201 o 409)": (r) => r.status === 201 || r.status === 409,
    "nunca devuelve error 500": (r) => r.status < 500,
  });
}
