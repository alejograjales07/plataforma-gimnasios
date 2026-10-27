# Diseño 05 – Estructura del backend y convenciones de la API

- **Fecha:** 2026-10-27
- **Estado:** Aprobado
- **Aplica a:** `backend/` (Spring Boot) y a todos los clientes que consumen la API
- **Decisiones relacionadas:** ADR 0001, ADR 0002, ADR 0003

## 1. Identificadores del proyecto

| Elemento | Valor |
|---|---|
| Paquete base Java | `co.gymplatform` |
| `groupId` Maven | `co.gymplatform` |
| `artifactId` Maven | `backend` |

El nombre es neutro a propósito: el producto se instala para varios gimnasios
(ADR 0002) y ningún identificador técnico debe mencionar a un cliente.

## 2. Organización por módulos

```
backend/src/main/java/co/gymplatform/
├── GymPlatformApplication.java
├── identity/          cuentas, autenticación, sesiones, perfiles
├── gymmanagement/     configuración del gimnasio, sedes, personal, roles
├── memberships/       planes, membresías, ingresos, invitados, vinculación
├── social/            noticias, publicaciones, comentarios, reacciones, amistades
├── classes/           clases grupales, reservas, instructores, clases personalizadas
├── moderation/        reportes y restricciones
├── notifications/     notificaciones y recordatorios
├── payments/          (se crea cuando corresponda; ver ADR 0003)
└── shared/            errores, auditoría, seguridad base, utilidades comunes
```

Dentro de cada módulo:

| Subpaquete | Contenido |
|---|---|
| `api` | Controladores REST y DTOs de entrada/salida |
| `application` | Servicios con reglas de negocio, permisos, transacciones y auditoría |
| `domain` | Entidades y conceptos del negocio |
| `infrastructure` | Repositorios y adaptadores a servicios externos |

### 2.1 Reglas entre módulos
- Un módulo **no** usa entidades, repositorios ni tablas de otro módulo.
- Los módulos se comunican mediante **servicios públicos** o **eventos de aplicación**
  (ej.: `classes` publica "clase creada" y `social` genera la noticia automática).
- **Spring Modulith** verificará estas reglas en las pruebas si existe una versión
  compatible con la versión de Spring Boot elegida; si no, se usarán pruebas de
  arquitectura equivalentes.

## 3. Responsabilidades por capa

| Capa | Hace | No hace |
|---|---|---|
| Controlador | Recibe la petición, valida formato (Bean Validation), invoca el servicio, devuelve DTO | Reglas de negocio, acceso a datos |
| Servicio | Reglas de negocio, verificación de permisos y alcance, transacciones, auditoría, eventos | Detalles de HTTP |
| Repositorio | Consultas a la base de datos | Decisiones de negocio |
| Entidad | Representa datos y protege invariantes | Salir directamente por la API |
| DTO | Contrato de entrada/salida de la API | Exponer campos internos o sensibles |

**Las entidades nunca se devuelven en la API.** El mapeo entidad ↔ DTO se escribe
explícitamente (sin librerías adicionales al inicio).

## 4. Convenciones de la API

| Tema | Convención |
|---|---|
| Prefijo | `/api/v1/` |
| Rutas | Sustantivos en plural, minúsculas, con guiones: `/api/v1/class-sessions/{id}/reservations` |
| JSON | Propiedades en `camelCase` |
| Identificadores | UUID en texto |
| Fecha y hora | ISO-8601 con zona: `2026-10-26T23:54:00-05:00` |
| Fecha de calendario | `2026-11-14` |
| Dinero | Pesos colombianos enteros: `"priceCop": 120000` |
| Listas administrativas | `?page=0&size=20` (tamaño máximo 100) |
| Feeds | Paginación por cursor: `?cursor=…&limit=20` |
| Códigos HTTP | `200`, `201` (creado), `204` (sin contenido), `400` (validación), `401` (no autenticado), `403` (sin permiso), `404` (no existe o no visible), `409` (conflicto de negocio), `429` (demasiadas peticiones) |
| Documentación | OpenAPI + Swagger UI, **solo en el perfil `local`** |

### 4.1 Errores: Problem Details (RFC 9457)

```json
{
  "type": "about:blank",
  "title": "Cupo agotado",
  "status": 409,
  "code": "CLASS_SESSION_FULL",
  "detail": "La sesión de Spinning del martes 7:00 p. m. ya no tiene cupos.",
  "instance": "/api/v1/class-sessions/0193.../reservations"
}
```

- `code`: identificador estable que usan las apps para decidir qué hacer.
- Errores de validación incluyen la lista de campos y mensajes.
- **Nunca** se devuelven trazas internas ni mensajes de la base de datos.

## 5. Configuración y secretos

- `application.yml` con perfiles `local`, `test` y `prod`.
- Secretos (contraseña de la base de datos, secreto de firma JWT) **solo** por
  variables de entorno.
- `backend/.env.example` documenta las variables sin valores reales.

## 6. Pruebas

| Tipo | Herramientas | Base de datos |
|---|---|---|
| Unitarias | JUnit 5, AssertJ, Mockito | Ninguna |
| Integración | Spring Boot Test + **Testcontainers** | PostgreSQL 18 en contenedor Docker, creado y destruido en cada ejecución |
| Arquitectura | Spring Modulith (o equivalente) | Ninguna |

- **No** se usa H2: su comportamiento difiere de PostgreSQL.
- Docker se usa **solo cuando se ejecutan pruebas de integración** (ver ADR 0001, nota del 2026-10-27).
- Futuro: GitHub Actions ejecutará las pruebas en cada `push`, verificando antes
  los minutos gratuitos disponibles.

## 7. Auditoría – `audit_logs`

| Columna | Tipo | Reglas |
|---|---|---|
| `id` | `uuid` | PK, `uuidv7()` |
| `actor_user_id` | `uuid` | FK → `users.id`. Nulo para procesos del sistema |
| `action` | `varchar(60)` | Ej.: `ROLE_GRANTED`, `MEMBERSHIP_DATES_CORRECTED` |
| `entity_type` | `varchar(60)` | Ej.: `membership` |
| `entity_id` | `uuid` | Registro afectado |
| `branch_id` | `uuid` | Opcional |
| `before_data` | `jsonb` | Valores anteriores (sin datos secretos) |
| `after_data` | `jsonb` | Valores nuevos (sin datos secretos) |
| `ip_address` | `inet` | Opcional |
| `created_at` | `timestamptz` | Obligatorio |

Solo inserción: la aplicación nunca modifica ni borra registros de auditoría.
Nunca se guardan contraseñas, tokens ni hashes.

## 8. Registros (logs)

- Formato estructurado con identificador de petición.
- Prohibido registrar contraseñas, tokens, documentos, teléfonos o cuerpos
  completos de peticiones con datos personales.

## 9. Verificación de versiones (Etapa 4)

Antes de generar el proyecto se verificará la compatibilidad entre la versión de
Spring Boot (4.1.x preferida), springdoc-openapi y Spring Modulith. Si alguna
librería no es compatible, se propondrá una alternativa antes de decidir.
