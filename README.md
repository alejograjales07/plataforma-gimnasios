# Plataforma digital para gimnasios

Plataforma integral que combina gestión de membresías, reservas de clases,
clases personalizadas, noticias institucionales y una red social privada para
miembros de gimnasios. Cada gimnasio recibe su **propia instalación**: app con
su nombre y marca en las tiendas, backend y base de datos independientes. Todas
las instalaciones se generan desde **el mismo código** con una configuración de
marca por cliente (ver [ADR 0002](docs/decisiones/0002-instalacion-por-gimnasio.md)).

**Cliente piloto previsto:** Imperial Gym (solo con datos ficticios hasta contar
con autorización formal y controles de protección de datos).

## Estado actual

| Etapa | Descripción | Estado |
|---|---|---|
| 0 | Diagnóstico e instalación del entorno | Completada |
| 1 | Organización del proyecto y repositorio | Completada |
| 2 | Arquitectura y diseño técnico | En curso |
| 3 | Base de datos local y migraciones | Pendiente |
| 4 | Backend mínimo | Pendiente |

El plan completo de etapas está en las instrucciones del proyecto.

## Modelo de producto

- **Una instalación por gimnasio** (single-tenant): datos físicamente separados.
- Un gimnasio puede tener **varias sedes** dentro de su instalación.
- **Regla de oro:** un solo código para todos los clientes. Nada específico de
  un gimnasio (nombre, logo, colores, identificadores de app) se escribe en el
  código; todo va en configuración. Imperial Gym es la primera configuración.

## Arquitectura

- **Monolito modular** con una **API REST** centralizada.
- Todas las interfaces (app móvil, web de usuarios y panel administrativo)
  consumen la misma API. Ningún cliente se conecta directamente a la base de datos.
- Módulos del backend: `identity`, `memberships`, `gym-management`, `social`,
  `classes`, `payments`, `notifications`, `moderation`.

## Estructura del repositorio

```
GYM/
├── backend/          API Spring Boot (pendiente, Etapa 4)
├── apps/
│   ├── mobile/       App Expo / React Native (pendiente, Etapa 12)
│   └── web/          Next.js: web de usuarios + panel /admin (pendiente, Etapa 13)
└── docs/
    ├── decisiones/   Registro de decisiones técnicas (ADR)
    └── requisitos/   Requisitos funcionales detallados
```

## Tecnologías y versiones del entorno de desarrollo

| Herramienta | Versión |
|---|---|
| Java (Eclipse Temurin, LTS) | 25 |
| Spring Boot | 4.1.x |
| Maven | Maven Wrapper incluido en el backend (no requiere instalación) |
| PostgreSQL | 18 (instalación local en Windows) |
| Node.js (LTS) / npm | 24 / 11 |
| React Native + Expo + TypeScript | Versión estable vigente al crear la app |
| React + Next.js + TypeScript | Versión estable vigente al crear la web |
| Git | 2.55 o superior |
| Docker Desktop | Para pruebas de integración y herramientas auxiliares |

Sistema de desarrollo de referencia: Windows 11, PowerShell, Visual Studio Code.

## Requisitos previos para desarrollar

1. Java 25 (Temurin) con `JAVA_HOME` configurado.
2. PostgreSQL 18 con su servicio en ejecución y `psql` en el PATH.
3. Node.js 24 LTS.
4. En PowerShell, directiva de ejecución `RemoteSigned` para el usuario actual
   (necesaria para `npm` y `npx`).

## Cómo ejecutar

Pendiente: se documentará cuando existan el backend y las aplicaciones.

## Seguridad y datos

- Los secretos se gestionan con variables de entorno. **Nunca** se suben
  archivos `.env` al repositorio; solo plantillas `.env.example` sin valores reales.
- Durante el desarrollo se usan exclusivamente **datos ficticios**.
- La cédula y los datos personales nunca se exponen en perfiles públicos ni en
  respuestas innecesarias de la API.

## Presupuesto

Etapa de desarrollo con costo **$0 COP**: todo funciona localmente. Cualquier
servicio externo se evaluará antes de usarlo (plan gratuito permanente, límites,
exigencia de tarjeta, uso comercial).

## Documentación

- [ADR 0001 – Stack tecnológico y entorno](docs/decisiones/0001-stack-y-entorno.md)
- [ADR 0002 – Una instalación por gimnasio](docs/decisiones/0002-instalacion-por-gimnasio.md)
- [ADR 0003 – Estrategia: complemento del sistema existente](docs/decisiones/0003-estrategia-complemento.md)
- [Diseño 01 – Identidad, usuarios y sedes](docs/diseno/01-identidad-y-sedes.md)
- [Diseño 02 – Roles y permisos](docs/diseno/02-roles-y-permisos.md)
- [Diseño 03 – Planes, membresías, ingresos y vinculación](docs/diseno/03-membresias.md)
- [Diseño 04 – Autenticación y sesiones](docs/diseno/04-autenticacion.md)
- [Diseño 05 – Estructura del backend y convenciones de la API](docs/diseno/05-backend-y-api.md)
- [Cliente piloto – Imperial Gym](docs/clientes/imperial-gym.md)
- [Requisitos – Clases y clases personalizadas](docs/requisitos/clases-y-clases-personalizadas.md)
- [Requisitos – Notificaciones y recordatorios](docs/requisitos/notificaciones-y-recordatorios.md)
