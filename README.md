# Sistema de Control de Acceso para Condominios

Plataforma web y API REST para gestionar el control de acceso vehicular y peatonal en condominios residenciales: pases con código QR, registro de visitantes y repartidores con autorización del residente, recepción y entrega de paquetería en caseta, bitácora auditable con evidencia fotográfica, notificaciones por correo SMTP y reportes en PDF.

---

## Requisitos Obligatorios Cubiertos

| Requisito | Implementación |
| :--- | :--- |
| **Corre en Docker / Nube** | `docker-compose.yml` (PostgreSQL 17 + Backend Spring Boot), `backend/Dockerfile` multi-stage y `render.yaml` |
| **Reporte PDF** | OpenPDF: `GET /api/accesos/reporte.pdf` (accesos) y `GET /api/paquetes/reporte.pdf` (paquetería) |
| **Almacenamiento de archivos** | Evidencias fotográficas (accesos, caseta, paquetería, perfil) validadas por *magic bytes* y persistidas en volumen Docker (`/app/uploads`) |
| **Notificación por correo** | `JavaMailSender` (Gmail SMTP con Contraseña de Aplicación): envío de QR al visitante, solicitud de autorización al residente, aviso de llegada y aviso de paquete en caseta |
| **Código en GitHub** | Repositorio modular (`backend/`, `postman/`, `k6/`, `docker-compose.yml`, `.env.example`, `README.md`) |
| **Colección Postman** | `postman/Condominios_Acceso.postman_collection.json` + ambiente `Condominios_Local.postman_environment.json` con tests automatizados |
| **Pruebas de carga K6** | `k6/k6_condominios.js` (carga por roles) y `k6/k6_concurrencia_qr.js` (doble escaneo simultáneo) |

---

## Roles del Sistema

- **ADMIN:** administra unidades habitacionales, usuarios (`ADMIN`, `GUARDIA`, `RESIDENTE`), consulta bitácora completa y descarga reportes PDF de accesos y paquetería.
- **GUARDIA:** escanea códigos QR (residentes y visitantes), registra repartidores/visitas en caseta (directo o solicitando autorización), adjunta fotos de evidencia, registra entradas/salidas y gestiona recepción/entrega de paquetes.
- **RESIDENTE:** muestra y renueva su QR personal, genera invitaciones/pre-autorizaciones QR, aprueba o rechaza visitantes/repartidores anunciados desde `/visita` o caseta, consulta su historial y revisa sus paquetes en caseta.

---

## Diagramas del Sistema

### 1. Diagrama Entidad-Relación (ER)

```mermaid
erDiagram
    USUARIOS ||--o| RESIDENTES : "tiene perfil"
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
        varchar foto_perfil_archivo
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
        App --> Sec["Spring Security (JWT + Argon2)"]
        App --> Ctrl["Controllers REST + Thymeleaf"]
        Ctrl --> Svc["Services (@Transactional + Validación)"]
        Svc --> QR["ZXing QR + OpenPDF"]
    end
    Svc -->|"JPA / Flyway V1..V6"| DB[("PostgreSQL 17")]
    Svc -->|"Magic Bytes + IO"| Vol[("Volumen Docker /app/uploads")]
    Svc -->|"TLS 587"| SMTP["Gmail SMTP (App Password)"]
```

### 3. Diagrama de Secuencia (Visitas QR, Repartidor y Paquetería)

```mermaid
sequenceDiagram
    actor R as Residente
    actor V as Visitante / Repartidor
    actor G as Guardia
    participant API as Backend Spring Boot
    participant Mail as Gmail SMTP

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

### Opción A: Todo con Docker Compose (Recomendada para demo)

1. Asegúrate de tener **Docker Desktop** abierto.
2. Copia `.env.example` a `.env` en la raíz del repositorio y ajusta tus valores:
   ```bash
   cp .env.example .env
   ```
3. Levanta PostgreSQL + Backend:
   ```bash
   docker compose up --build
   ```
4. Abre en tu navegador: **http://localhost:8080/login**

---

### Opción B: Desarrollo local con IntelliJ IDEA (macOS Apple Silicon)

1. Abre **Docker Desktop** y levanta solo PostgreSQL desde `backend/`:
   ```bash
   docker compose -f backend/docker-compose.yml up -d
   ```
2. En **IntelliJ IDEA Ultimate**:
   - Abre la carpeta raíz `condominios-acceso` o importa `backend/pom.xml` como proyecto Maven.
   - Verifica **Project SDK = Java 21**.
   - En la configuración de ejecución de `BackendApplication`, agrega las variables de tu `.env` (o usa valores por defecto de desarrollo).
3. Ejecuta `BackendApplication` o compila con:
   ```bash
   cd backend && ./mvnw spring-boot:run
   ```

---

## Configuración de Correo Real (Gmail SMTP con Contraseña de Aplicación)

Para enviar correos reales en la demo sin exponer tu contraseña principal:

1. Entra a tu cuenta de Google -> **Seguridad** -> activa **Verificación en 2 pasos**.
2. Busca **Contraseñas de aplicaciones**, crea una app llamada `Condominios` y copia la clave de 16 caracteres (sin espacios).
3. En tu archivo `.env` (o en las variables de entorno de Render/Railway), configura:
   ```env
   MAIL_ENABLED=true
   MAIL_HOST=smtp.gmail.com
   MAIL_PORT=587
   MAIL_USERNAME=tu_correo@gmail.com
   MAIL_PASSWORD=tu_app_password_de_16_caracteres
   MAIL_FROM=tu_correo@gmail.com
   ```
> **Nota:** Las cuentas demo terminadas en `.local` omiten el envío SMTP automáticamente para no provocar rebotes. Para probar correos reales en la demo, crea un residente y/o visitante con un correo real desde el panel de `ADMIN` o Postman.

---

## Credenciales Iniciales de Demo (`DataSeeder`)

Cuando `SEED_DEMO_DATA=true`, al iniciar el backend se crean automáticamente:

| Rol | Correo | Contraseña | Unidad |
| :--- | :--- | :--- | :--- |
| `ADMIN` | `admin@condominios.local` | `AdminCondo2026!` *(o `SEED_ADMIN_PASSWORD`)* | — |
| `ADMIN` | `admin2@condominio.local` | `DemoCondo2026!` *(o `SEED_DEMO_PASSWORD`)* | — |
| `GUARDIA` | `guardia1@condominio.local` | `DemoCondo2026!` | — |
| `GUARDIA` | `guardia2@condominio.local` | `DemoCondo2026!` | — |
| `RESIDENTE` | `residente1@condominio.local` | `DemoCondo2026!` | `A-101` |
| `RESIDENTE` | `residente2@condominio.local` | `DemoCondo2026!` | `A-102` |
| `RESIDENTE` | `residente3@condominio.local` | `DemoCondo2026!` | `B-201` |
| `RESIDENTE` | `residente4@condominio.local` | `DemoCondo2026!` | `B-202` |

---

## Pruebas en Postman y K6

### Postman
1. Importa `postman/Condominios_Acceso.postman_collection.json`.
2. Importa `postman/Condominios_Local.postman_environment.json` y selecciónalo arriba a la derecha.
3. Ejecuta el **Collection Runner** en orden (`01` a `06`). Todas las peticiones incluyen assertions (`pm.test`) y prueban los casos del **"Cliente Tóxico"**:

| Caso de Cliente Tóxico | Respuesta Esperada |
| :--- | :--- |
| JWT vencido o manipulado | `401 Unauthorized` |
| Correo inválido en invitación | `400 Bad Request` |
| Visitante sin invitación / QR inexistente | `404 Not Found` |
| QR ya usado o vencido | `409 Conflict` / `400 Bad Request` |
| QR perteneciente a otra unidad | `409 Conflict` |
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

## Despliegue en la Nube (Render)

1. Conecta el repositorio en **Render** usando el archivo `render.yaml` (Blueprint) o creando un **Web Service (Docker)** apuntando a `./backend/Dockerfile` con contexto `./backend` y disco persistente montado en `/app/uploads`.
2. Crea una base **PostgreSQL** en Render y configura `DB_URL` en formato JDBC (`jdbc:postgresql://<host>:5432/<db>`), `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, `PUBLIC_BASE_URL` (URL pública de Render) y tus variables `MAIL_*` de Gmail.

---

## Guía Rápida para el Equipo (Documentación y Demo del Martes)

- **Persona 1 (Arquitectura y Problema):** Presentar el problema de seguridad en casetas (bitácoras en papel, suplantación, paquetes perdidos) y los diagramas de Arquitectura y ER.
- **Persona 2 (Demo en vivo - Flujo Residente y Visitas QR):** Crear invitación con correo real, mostrar el QR recibido, escanear en caseta y mostrar el aviso de llegada por correo.
- **Persona 3 (Demo en vivo - Repartidores y Paquetería):** Registrar repartidor sin aviso con foto en caseta -> residente aprueba -> registrar paquete con foto -> marcar como entregado -> descargar ambos reportes PDF.
- **Persona 4 (Pruebas "Cliente Tóxico" y Rendimiento):** Ejecutar carpeta `06 - Pruebas Cliente Tóxico` en Postman y `k6/k6_concurrencia_qr.js` demostrando cero errores 500 y resistencia a concurrencia/seguridad.
