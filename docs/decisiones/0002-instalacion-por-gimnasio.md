# ADR 0002 – Una instalación independiente por gimnasio

- **Fecha:** 2026-10-24
- **Estado:** Aceptada

## Contexto

El producto se desarrolla tomando un gimnasio real como referencia y posible
primer cliente, pero debe poder venderse a cualquier gimnasio. Requisitos expresados por el dueño del producto:

- La app debe aparecer en App Store y Play Store **con el nombre y la marca del
  gimnasio** (por ejemplo, "Gimnasio Ejemplo"), no con el de una plataforma genérica.
- Para un nuevo cliente debe bastar con cambiar nombre, logos y configuración;
  sus usuarios y datos deben ser completamente independientes.

Se evaluaron tres modelos:

| Modelo | Descripción |
|---|---|
| Multi-tenant con esquema compartido | Una base de datos para todos; cada tabla con `organization_id`. |
| Multi-tenant con esquema por cliente | Una base de datos; tablas separadas por cliente. |
| **Single-tenant por instalación** | Cada cliente tiene su propia app, backend y base de datos, generados desde el mismo código. |

## Decisión

Se adopta **una instalación independiente por gimnasio (single-tenant)**:

1. Cada gimnasio tiene **su propia app** publicada con su marca, **su propio
   backend** y **su propia base de datos**.
2. Las cuentas de usuario pertenecen a la instalación. Una persona que use dos
   gimnasios tendrá una cuenta en cada uno.
3. La comunidad social es la del gimnasio; el alias es único dentro de la instalación.
4. Dentro de una instalación, el gimnasio puede tener **varias sedes**.
5. Identificadores **UUID v7** (generados con `uuidv7()` de PostgreSQL 18) y
   fechas en **UTC** (`timestamptz`), con la zona horaria del gimnasio en su configuración.

## Regla de oro

> **Un solo código para todos los gimnasios. Nunca se copia el proyecto por cliente.**

- Nada específico de un cliente (nombre, logo, colores, identificador de app,
  zona horaria, textos legales) se escribe en el código: va en **configuración
  de marca** y en **variables de entorno**, una por cliente.
- Las diferencias funcionales entre gimnasios se resuelven con **configuración**
  (por ejemplo, activar o desactivar clases personalizadas), nunca con ramas o
  copias del código.
- El gimnasio de referencia será la primera configuración.

## Consecuencias

**Positivas**

- Código más simple: no hay que filtrar cada consulta por organización.
- Aislamiento físico de datos entre gimnasios; desaparece el riesgo de fuga
  entre clientes por un error de filtrado.
- Roles de protección de datos claros: cada gimnasio es responsable de sus datos;
  el proveedor técnico actúa como encargado.
- Entregar o eliminar los datos de un cliente que se retira es sencillo.
- Compatible con la regla 4.2.6 de las normas de revisión de Apple: las apps
  generadas desde una plantilla comercial deben publicarse desde la cuenta de
  desarrollador del dueño del contenido (el gimnasio). *Verificar la redacción
  vigente antes de publicar.*

**Negativas y costos**

- Cada gimnasio necesita su propio alojamiento de backend y base de datos en
  producción; ese costo debe incluirse en el precio al cliente.
- Las actualizaciones se despliegan una vez por cliente; con varios clientes
  será necesario automatizar despliegues y migraciones.
- Un instructor externo que trabaje en dos gimnasios tendrá dos cuentas.
- No hay funciones que crucen gimnasios (por ejemplo, comunidad compartida).
- Migrar en el futuro a un modelo multi-tenant tendría un costo considerable.

## Cuándo revisar esta decisión

- Si el número de clientes hace inmanejable el despliegue individual aun con automatización.
- Si aparece un requisito de negocio que exija compartir datos entre gimnasios.

## Reemplaza

Reemplaza el supuesto "producto multi-organización" mencionado en el contexto del ADR 0001.
