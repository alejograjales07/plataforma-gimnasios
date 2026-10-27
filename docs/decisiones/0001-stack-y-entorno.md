# ADR 0001 – Stack tecnológico y entorno de desarrollo

- **Fecha:** 2026-10-24
- **Estado:** Aceptada

## Contexto

Se construirá una plataforma para gimnasios (membresías, clases, clases
personalizadas, noticias, red social privada, pagos) con app móvil, web de
usuarios y panel administrativo. Restricciones principales:

- Presupuesto de desarrollo de **$0 COP**.
- Equipo de desarrollo: Windows 11 Home, **7,4 GB de RAM**, ~43 GB libres.
- Dispositivo de pruebas móvil: iPhone 13 Pro.
- Producto vendible a varios gimnasios con aislamiento de datos.
  *Nota: el modelo concreto (una instalación por gimnasio) se definió en el ADR 0002.*

## Decisiones

| # | Decisión | Motivo |
|---|---|---|
| 1 | **Monolito modular + API REST** | Más simple de desarrollar y mantener que microservicios; permite escalar progresivamente. |
| 2 | **Java 25 LTS (Eclipse Temurin)** | Versión LTS con soporte de seguridad a largo plazo; distribución gratuita y de código abierto. Se reemplazó Oracle JDK 22, que no era LTS y ya no recibía parches. |
| 3 | **Spring Boot 4.1.x** | Versión estable vigente; compatible con Java 17 a 26. |
| 4 | **Maven Wrapper** en lugar de Maven global | Fija la versión de Maven dentro del proyecto; nada que instalar. |
| 5 | **PostgreSQL 18 instalado localmente** | Última versión estable (la 19 aún era release candidate). Costo cero y sin dependencia de proveedores externos. |
| 6 | ~~Sin Docker en esta etapa~~ **Docker para pruebas** (modificada el 2026-10-27) | Por decisión del dueño del producto se instala Docker Desktop (gratuito para uso personal y pequeñas empresas). Para cuidar la RAM: PostgreSQL sigue instalado de forma nativa para el desarrollo diario; Docker se usa para pruebas de integración (Testcontainers) y herramientas auxiliares como Mailpit, con memoria limitada y sin arranque automático. |
| 7 | **Node.js 24 LTS** | LTS activa y estable. Node 26 estaba recién entrando a LTS. Expo SDK actual exige Node ≥ 22.13. |
| 8 | **Pruebas móviles con Expo Go en iPhone real** | El emulador de Android consume demasiada RAM. Probar en el dispositivo es gratuito. |
| 9 | **Panel administrativo dentro de la app Next.js (`/admin`)** | Menos RAM, menos duplicación y un solo despliegue. La seguridad la garantiza el backend en cada petición. Puede separarse en el futuro sin cambiar la API. |
| 10 | **Monorepositorio** (`backend/`, `apps/mobile`, `apps/web`, `docs/`) | Un solo historial, documentación centralizada y cambios coordinados entre capas. |
| 11 | **Saltos de línea LF** controlados por `.gitattributes` | Comportamiento idéntico en cualquier equipo; evita fallos de scripts como `mvnw`. |
| 12 | **PowerShell con directiva `RemoteSigned` (CurrentUser)** | Necesario para ejecutar `npm`/`npx`; mantiene bloqueados los scripts descargados sin firma. |

## Alternativas consideradas

- **NestJS (TypeScript) para el backend:** compartiría lenguaje con móvil y web,
  pero se priorizó Spring Boot por su madurez en seguridad y el plan inicial del proyecto.
- **Base de datos administrada gratuita (p. ej. Supabase) desde el inicio:**
  descartada para desarrollo; los planes gratuitos tienen límites y pausas por
  inactividad. Se evaluará en la etapa de despliegue.

## Consecuencias

- Todo el desarrollo funciona sin conexión a servicios de pago.
- El código debe permitir migrar de PostgreSQL local a uno administrado
  cambiando solo configuración (variables de entorno), no reglas de negocio.
- Las versiones exactas de Expo y Next.js se fijarán al crear cada app.
- Publicar la app en el App Store tiene un costo anual (Apple Developer Program);
  se decidirá en la etapa de lanzamiento.
