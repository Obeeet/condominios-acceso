# Sistema de Control de Acceso para Condominios

Plataforma web y API REST para gestionar el control de acceso vehicular y peatonal en condominios residenciales: pases con código QR, registro de visitantes y repartidores con autorización del residente, recepción y entrega de paquetería en caseta, bitácora auditable con evidencia fotográfica, notificaciones por correo SMTP y reportes en PDF.

---

## Requisitos Obligatorios Cubiertos

| Requisito | Implementación |
| :--- | :--- |
| **Corre en Docker / Nube** | `docker-compose.yml` (PostgreSQL 17 + Mailpit + Backend Spring Boot), `backend/Dockerfile` multi-stage y `render.yaml` |
| **Reporte PDF** | OpenPDF: `GET /api/accesos/reporte.pdf` (accesos) y `GET /api/paquetes/reporte.pdf` (paquetería) |
| **Almacenamiento de archivos** | Evidencias fotográficas (accesos, caseta, paquetería, perfil) validadas por *magic bytes* y persistidas en volumen Docker (`/app/uploads`) |
| **Notificación por correo** | `JavaMailSender` (Mailpit local en `http://localhost:8025` por defecto, o Gmail SMTP real con Contraseña de Aplicación): verificación de correo, QR al visitante, solicitud al residente, llegada/salida y paquete en caseta |
| **Código en GitHub** | Repositorio modular (`backend/`, `postman/`, `k6/`, `docker-compose.yml`, `.env.example`, `README.md`) |
| **Colección Postman** | `postman/Condominios_Acceso.postman_collection.json`, ambientes Local/Cloud y `postman/evidencia_demo.png` con tests automatizados |
| **Pruebas de carga K6** | `k6/k6_condominios.js` (carga por roles) y `k6/k6_concurrencia_qr.js` (doble escaneo simultáneo) |

---

## Roles del Sistema

- **ADMIN:** administra unidades habitacionales, usuarios (`ADMIN`, `GUARDIA`, `RESIDENTE`), verifica o desactiva cuentas desde el panel, consulta bitácora completa y descarga reportes PDF de accesos y paquetería.
- **GUARDIA:** escanea códigos QR (residentes y visitantes), registra repartidores/visitas en caseta (directo o solicitando autorización), adjunta fotos de evidencia, registra entradas/salidas y gestiona recepción/entrega de paquetes.
- **RESIDENTE:** muestra y renueva su QR personal, genera invitaciones/pre-autorizaciones QR, aprueba o rechaza visitantes/repartidores anunciados desde `/visita` o caseta, consulta su historial y revisa sus paquetes en caseta.

---

## Diagramas del Sistema

### 1. Diagrama Entidad-Relación (ER)

```mermaid
erDiagram
    USUARIOS ||--o| RESIDENTES : "tiene perfil"
    USUARIOS ||--o{ TOKENS_VERIFICACION_CORREO : "verifica correo"
    UNIDADES ||--o{ RESIDENTES : "aloja"
    UNIDADES ||--o{ INVITACIONES : "recibe"
    RESIDENTES ||--o{ INVITACIONES : "autoriza"
    VISITANTES ||--o{ INVITACIONES : "asociado a"
    INVITACIONES ||--o{ REGISTROS_ACCESO : "genera"
    UNIDADES ||--o{ REGISTROS_ACCESO : "registra"
    RESIDENTES ||--o{ REGISTROS_ACCESO : "entra o sale"
    VISITANTES ||--o{ REGISTROS_ACCESO : "ingresa"
    USUARIOS ||--o{ REGISTROS_ACCESO : "guardia entrada/salida"
    UNIDADES ||--o{ PAQUETES : "destinado a"
    USUARIOS ||--o{ PAQUETES : "recibe/entrega guardia"

    USUARIOS {
        bigint id PK
        varchar nombre
        varchar correo UK
        varchar password_hash
        varchar rol
        boolean activo
        boolean correo_verificado
        timestamp correo_verificado_en
        varchar foto_perfil_archivo
    }
    TOKENS_VERIFICACION_CORREO {
        bigint id PK
        bigint usuario_id FK
        varchar token_hash UK
        timestamp expira_en
        timestamp usado_en
        timestamp creado_en
    }
    UNIDADES {
        bigint id PK
        varchar codigo UK
        varchar torre_o_calle
        varchar numero_o_lote
        boolean activa
    }
    RESIDENTES {
        bigint id PK
        bigint usuario_id FK
        bigint unidad_id FK
        varchar telefono
        varchar codigo_qr UK
        timestamp codigo_qr_expira_en
    }
    VISITANTES {
        bigint id PK
        varchar nombre
        varchar correo
        varchar telefono
        varchar empresa
    }
    INVITACIONES {
        bigint id PK
        varchar codigo_qr UK
        bigint unidad_id FK
        bigint residente_id FK
        bigint visitante_id FK
        varchar tipo_visita
        varchar estado
        timestamp vigencia_inicio
        timestamp vigencia_fin
        varchar evidencia_archivo
        bigint version
    }
    REGISTROS_ACCESO {
        bigint id PK
        bigint invitacion_id FK
        bigint unidad_id FK
        bigint residente_id FK
        bigint guardia_entrada_id FK
        bigint guardia_salida_id FK
        varchar tipo_visita
        varchar metodo_acceso
        varchar evidencia_archivo
        timestamp fecha_entrada
        timestamp fecha_salida
    }
    PAQUETES {
        bigint id PK
        bigint unidad_id FK
        bigint guardia_recepcion_id FK
        bigint guardia_entrega_id FK
        varchar empresa
        varchar descripcion
        varchar codigo_rastreo
        varchar foto_archivo
        varchar estado
        timestamp fecha_recepcion
        timestamp fecha_entrega
        bigint version
    }
```

### 2. Diagrama de Arquitectura

```mermaid
flowchart LR
    Cliente["Navegador Web / Escáner QR / Postman / k6"] -->|"HTTPS / REST + JWT"| App["Spring Boot 4.2 (Java 21)"]
    subgraph Backend["Backend Docker (Puerto 8080)"]
        App --> Sec["Spring Security (JWT + Argon2 + Google Sign-In ID Token)"]
        App --> Ctrl["Controllers REST + Thymeleaf"]
        Ctrl --> Svc["Services (@Transactional + Validación)"]
        Svc --> QR["ZXing QR + OpenPDF"]
    end
    Svc -->|"JPA / Flyway V1..V7"| DB[("PostgreSQL 17")]
    Svc -->|"Magic Bytes + IO"| Vol[("Volumen Docker /app/uploads")]
    Svc -->|"SMTP (TLS 587 / 1025)"| SMTP["Gmail SMTP / Mailpit (:8025)"]
```

### 3. Diagrama de Secuencia (Visitas QR, Repartidor y Paquetería)

```mermaid
sequenceDiagram
    actor R as Residente
    actor V as Visitante / Repartidor
    actor G as Guardia
    participant API as Backend Spring Boot
    participant Mail as Gmail SMTP / Mailpit

    Note over R,Mail: Flujo 1 - Invitación QR o Repartidor pre-autorizado
    R->>API: POST /api/invitaciones
    API->>Mail: Envía correo con QR (ZXing)
    V->>G: Presenta código QR en caseta
    G->>API: POST /api/accesos/escanear
    API->>Mail: Aviso de llegada al residente
    API-->>G: 200 OK (Entrada registrada)

    Note over R,Mail: Flujo 2 - Repartidor sin aviso en caseta
    G->>API: POST /api/invitaciones/solicitud-caseta (+ foto)
    API->>Mail: Solicita Autorizar o Rechazar al residente
    R->>API: PATCH /api/invitaciones/{id}/aprobar
    G->>API: POST /api/accesos/validar-qr
    API-->>G: 201 Created

    Note over R,Mail: Flujo 3 - Paquetería en caseta
    G->>API: POST /api/paquetes + POST /api/paquetes/{id}/foto
    API->>Mail: Notifica paquete en caseta al residente
    R->>G: Recoge paquete en caseta
    G->>API: PATCH /api/paquetes/{id}/entregar
    API-->>G: 200 OK (ENTREGADO)
```

---

## Cómo Ponerlo a Andar

### Opción A: Todo con Docker Compose — Windows, macOS (Intel / Apple Silicon) y Linux (Recomendada)

1. Instala y abre **Docker Desktop** (Windows/macOS) o **Docker Engine + Compose** (Linux).
2. *(Opcional)* Si quieres personalizar claves o activar Gmail real, copia `.env.example` a `.env`:
   ```bash
   cp .env.example .env
   ```
   *(Sin `.env`, ya arranca listo con valores de desarrollo y bandeja local **Mailpit**).*
3. Levanta PostgreSQL + Mailpit + Backend desde la raíz del repositorio:
   ```bash
   docker compose up --build
   ```
4. Abre en tu navegador:
   - **Sistema:** http://localhost:8080/login
   - **Bandeja de correo local (Mailpit):** http://localhost:8025 *(aquí llegan al instante los correos con QR, avisos y enlaces de verificación cuando usas la configuración local por defecto)*.

---

### Opción B: Desarrollo local con IntelliJ IDEA / Terminal

1. Levanta PostgreSQL y Mailpit desde `backend/`:
   ```bash
   docker compose -f backend/docker-compose.yml up -d
   ```
2. En **IntelliJ IDEA**:
   - Abre la carpeta raíz `condominios-acceso` o importa `backend/pom.xml` como proyecto Maven.
   - Verifica **Project SDK = Java 21**.
   - En la configuración de ejecución de `BackendApplication`, agrega las variables de tu `.env` (o usa valores por defecto de desarrollo; si quieres ver correos en Mailpit local pon `MAIL_ENABLED=true`, `MAIL_HOST=localhost`, `MAIL_PORT=1025`, `MAIL_SMTP_AUTH=false`, `MAIL_SMTP_STARTTLS=false`).
3. Ejecuta `BackendApplication` o compila con:
   ```bash
   cd backend && ./mvnw spring-boot:run
   ```

---

## Configuración de Correo Real (Gmail SMTP con Contraseña de Aplicación)

Para enviar correos reales a bandejas Gmail/Outlook en la demo sin exponer tu contraseña principal:

1. Entra a tu cuenta de Google -> **Seguridad** -> activa **Verificación en 2 pasos**.
2. Busca **Contraseñas de aplicaciones**, crea una app llamada `Condominios` y copia la clave de 16 caracteres (sin espacios).
3. En tu archivo `.env` (en la raíz del proyecto), sustituye el bloque de Mailpit por:
   ```env
   MAIL_ENABLED=true
   MAIL_HOST=smtp.gmail.com
   MAIL_PORT=587
   MAIL_SMTP_AUTH=true
   MAIL_SMTP_STARTTLS=true
   MAIL_USERNAME=tu_correo@gmail.com
   MAIL_PASSWORD=tu_app_password_de_16_caracteres
   MAIL_FROM=tu_correo@gmail.com
   ```
   Y vuelve a levantar con `docker compose up -d`.
> **Nota:** Las cuentas demo terminadas en `.local` omiten el envío SMTP automáticamente para no provocar rebotes. Para probar correos reales en la demo, crea un residente y/o visitante con un correo real desde el panel de `ADMIN` o Postman.

---

## Credenciales Iniciales de Demo (`DataSeeder`)

Cuando `SEED_DEMO_DATA=true`, al iniciar el backend se crean automáticamente (ya verificadas para demo):

| Rol | Correo | Contraseña | Unidad |
| :--- | :--- | :--- | :--- |
| `ADMIN` | `admin@condominios.local` | `AdminCondo2026!` *(o `SEED_ADMIN_PASSWORD`)* | — |
| `ADMIN` | `admin2@condominio.local` | `DemoCondo2026!` *(o `SEED_DEMO_PASSWORD`)* | — |
| `GUARDIA` | `guardia1@condominio.local` | `DemoCondo2026!` | — |
| `GUARDIA` | `guardia2@condominio.local` | `DemoCondo2026!` | — |
| `GUARDIA` | `guardia3@condominio.local` | `DemoCondo2026!` | — |
| `RESIDENTE` | `residente1@condominio.local` | `DemoCondo2026!` | `A-101` |
| `RESIDENTE` | `residente2@condominio.local` | `DemoCondo2026!` | `A-102` |
| `RESIDENTE` | `residente3@condominio.local` | `DemoCondo2026!` | `B-201` |
| `RESIDENTE` | `residente4@condominio.local` | `DemoCondo2026!` | `B-202` |

> **Cuentas nuevas y Google Sign-In:** Cualquier cuenta nueva creada por un `ADMIN` nace pendiente de verificación de correo (`403` al intentar iniciar sesión hasta verificar). Puede verificarse de 3 formas:
> 1. Haciendo clic en el enlace recibido por correo (`/verificar-correo?token=...`).
> 2. Iniciando sesión con el botón **Continuar con Google** (si `GOOGLE_CLIENT_ID` está configurado y la cuenta fue dada de alta previamente por el `ADMIN`).
> 3. Desde el panel de `ADMIN` en la tabla **"Usuarios del sistema"**, pulsando **"Verificar manual"** (útil si el usuario no tiene acceso inmediato a su correo).

---

## Pruebas en Postman y K6

### Postman
1. Importa `postman/Condominios_Acceso.postman_collection.json`.
2. Importa `postman/Condominios_Local.postman_environment.json` (o `postman/Condominios_Cloud.postman_environment.json` para el despliegue en la nube) y selecciónalo arriba a la derecha.
3. Si deseas probar manualmente subida de archivo de evidencia, usa la imagen de muestra `postman/evidencia_demo.png`.
4. Ejecuta el **Collection Runner** en orden (`01` a `06`). Todas las peticiones incluyen assertions (`pm.test`) y prueban los casos del **"Cliente Tóxico"**:

| Caso de Cliente Tóxico | Respuesta Esperada |
| :--- | :--- |
| JWT vencido o manipulado | `401 Unauthorized` |
| Correo inválido en invitación | `400 Bad Request` |
| Visitante sin invitación / QR inexistente | `404 Not Found` |
| QR ya usado o vencido | `409 Conflict` / `400 Bad Request` |
| QR perteneciente a otra unidad | `409 Conflict` |
| URL QR malformada (`?r=%ZZ`) | `400 Bad Request` (cero `500`) |
| Parámetro `periodo` extraño en PDF | `200 OK` con nombre sanitizado (`reporte-accesos-diario.pdf`) |
| Dos guardias escaneando el mismo QR a la vez (`@Version`) | Uno `201` y el segundo `409 Conflict` (cero `500`) |
| Archivo > 5 MB o extensión/contenido falsificado (*magic bytes*) | `413 Payload Too Large` / `400 Bad Request` |
| Residente viendo QR, invitación, evidencia o paquetes de otra unidad | `403 Forbidden` |
| Repartidor fuera de ventana de vigencia autorizada | `400 Bad Request` |
| Paquete para unidad inexistente | `404 Not Found` |
| Entregar un paquete ya marcado como `ENTREGADO` | `409 Conflict` |

### K6 (Carga y Concurrencia)

```bash
# Prueba de carga por roles (Login, Accesos y Paquetería)
k6 run -e SEED_PASSWORD=DemoCondo2026! k6/k6_condominios.js

# Prueba de concurrencia: 2 guardias validando el mismo QR exactamente al mismo tiempo
k6 run -e SEED_PASSWORD=DemoCondo2026! k6/k6_concurrencia_qr.js
```

---

## Despliegue en Railway.app (Recomendado)

El proyecto incluye `backend/railway.json` y soporte automático de variables `PG*`, `PORT`, proxy HTTPS y envío de correo por HTTPS (`BREVO_API_KEY`):

1. En **Railway.app**, crea un **New Project** -> **Deploy from GitHub repo** seleccionando `Obeeet/condominios-acceso`.
2. En el servicio de la app -> **Settings**:
   - **Root Directory:** `backend` *(Railway detecta automáticamente `backend/Dockerfile` y `backend/railway.json`)*.
   - **Networking -> Public Networking:** pulsa **Generate Domain** para obtener tu URL `https://<tu-app>.up.railway.app`.
   - **Volumes -> Add Volume:** monta un volumen en **`/app/uploads`** para persistir todas las fotos de evidencia y perfiles entre reinicios.
3. En el mismo proyecto de Railway, pulsa **+ Create -> Database -> Add PostgreSQL**.
4. En **Variables** del servicio backend, agrega:
   ```env
   PGHOST=${{Postgres.PGHOST}}
   PGPORT=${{Postgres.PGPORT}}
   PGDATABASE=${{Postgres.PGDATABASE}}
   PGUSER=${{Postgres.PGUSER}}
   PGPASSWORD=${{Postgres.PGPASSWORD}}
   PUBLIC_BASE_URL=https://${{RAILWAY_PUBLIC_DOMAIN}}
   JWT_SECRET=genera_una_clave_larga_y_segura_de_al_menos_32_caracteres
   UPLOADS_DIR=/app/uploads
   SEED_ADMIN_EMAIL=admin@condominios.local
   SEED_ADMIN_PASSWORD=AdminCondo2026!
   SEED_DEMO_DATA=true
   SEED_DEMO_PASSWORD=DemoCondo2026!
   VERIFICACION_REQUERIDA=true
   MAIL_ENABLED=true
   MAIL_FROM=tu_correo_verificado_en_brevo@gmail.com
   MAIL_FROM_NAME=Condominios Acceso
   BREVO_API_KEY=xkeysib-tu-api-key-gratuita-de-brevo
   ```
   > **¿Por qué `BREVO_API_KEY` en Railway?** Los planes Free, Trial y Hobby (\$5) de Railway bloquean la salida SMTP tradicional (puertos `25`, `465`, `587`). Con la API gratuita de Brevo (300 correos/día) el backend envía correos reales por HTTPS (puerto `443`) sin pagar el plan Pro (\$20). Si subes a plan Pro, puedes borrar `BREVO_API_KEY` y usar tus variables `MAIL_HOST=smtp.gmail.com` y `MAIL_PORT=587`.

---

## Despliegue en la Nube (Render)

1. Conecta el repositorio en **Render** usando el archivo `render.yaml` (Blueprint) o creando un **Web Service (Docker)** apuntando a `./backend/Dockerfile` con contexto `./backend`. *(Nota: el plan Free no permite discos persistentes; si subes a `plan: starter`, descomenta el bloque `disk:` en `render.yaml` para persistir `/app/uploads` entre reinicios).*
2. Crea una base **PostgreSQL** en Render y configura `DB_URL` en formato JDBC (`jdbc:postgresql://<host>:5432/<db>`), `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `PUBLIC_BASE_URL` (URL pública de Render), `GOOGLE_CLIENT_ID` (opcional) y tus variables `MAIL_*` de Gmail (o `BREVO_API_KEY` si usas plan Free).
3. **Importante sobre correo en Render Free:** En el plan gratuito de Render los puertos SMTP salientes (`25`, `465`, `587`) suelen estar bloqueados. Usa `BREVO_API_KEY` para envío por HTTPS, o corre el proyecto localmente con `docker compose up --build`.

---

## Guía Rápida para el Equipo (Documentación y Demo del Martes)

- **Persona 1 (Arquitectura y Problema):** Presentar el problema de seguridad en casetas (bitácoras en papel, suplantación, paquetes perdidos) y los diagramas de Arquitectura y ER.
- **Persona 2 (Demo en vivo - Flujo Residente y Visitas QR):** Crear invitación con correo real, mostrar el QR recibido, escanear en caseta y mostrar el aviso de llegada por correo.
- **Persona 3 (Demo en vivo - Repartidores y Paquetería):** Registrar repartidor sin aviso con foto en caseta -> residente aprueba -> registrar paquete con foto -> marcar como entregado -> descargar ambos reportes PDF.
- **Persona 4 (Pruebas "Cliente Tóxico" y Rendimiento):** Ejecutar carpeta `06 - Pruebas Cliente Tóxico` en Postman y `k6/k6_concurrencia_qr.js` demostrando cero errores 500 y resistencia a concurrencia/seguridad.
