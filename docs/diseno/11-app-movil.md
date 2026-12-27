# Diseño 11 — App móvil

Estado: **Aprobado (2026-12-15)** · Etapa 12 · Relacionado: [Diseño 04](04-autenticacion.md) (sesiones), [Diseño 06](06-comunidad.md) (comunidad), [Diseño 07](07-clases.md) (clases), [Diseño 09](09-notificaciones.md) (avisos), [Diseño 10](10-pagos.md) (pagos).

## 1. Objetivo

Una app para iPhone y Android, con la marca de cada gimnasio, que consume la
misma API del backend. Todas las reglas y permisos siguen en el backend: la app
solo muestra u oculta botones según los permisos que le informa `GET /api/v1/me`.

## 2. Para quién es

| Persona | Qué hace en la app |
|---|---|
| Miembro | Su membresía, noticias, clases y reservas, clases personalizadas, comunidad, avisos y compra de membresía en línea |
| Instructor | Lo mismo, más sus franjas y solicitudes de clases personalizadas |
| Personal con `news.publish` (la cuenta del gimnasio) | Publicar y retirar **noticias oficiales** desde el celular, con fotos cuando estén disponibles (sección 9) |

Recepción y administración (vincular miembros, vender, caja del día, planes,
reglas, reportes) van en la **web** (Etapa 13): son tareas de mostrador. La web
también podrá publicar noticias; las dos usan la misma API.

## 3. Tecnologías

| Pieza | Elección | Por qué |
|---|---|---|
| Base | Expo, la versión estable que soporte el **Expo Go de la App Store** en ese momento | Probar en el iPhone sin compilar ni pagar |
| Lenguaje | TypeScript estricto | Errores detectados antes de ejecutar |
| Navegación | Expo Router (rutas por archivos) | Estándar de Expo |
| Datos del servidor | TanStack Query | Carga, errores, reintentos y actualización de listas sin código repetido |
| Sesión | `expo-secure-store` (Keychain en iOS) | Lo exige el Diseño 04 |
| Pagos | `expo-web-browser` | La página de pago se abre en un navegador seguro dentro de la app; la tarjeta nunca pasa por la app |
| Pruebas | Jest (`jest-expo`) y Testing Library | Pruebas del cliente de la API, la sesión y pantallas clave |

Todas son gratuitas y de código abierto. No se usa ningún servicio de pago.

## 4. Estructura

```
mobile/
  app/                     rutas (Expo Router)
    (auth)/                bienvenida, iniciar sesión, registro, verificar correo, recuperar contraseña
    (app)/                 pestañas: Inicio, Clases, Comunidad, Avisos, Perfil
  src/
    api/                   cliente HTTP, tipos de la API y errores (Problem Details)
    auth/                  sesión: tokens, renovación, cierre
    components/            piezas reutilizables
    config/                marca y dirección del backend
  .env.example             EXPO_PUBLIC_API_URL (sin secretos)
```

## 5. Pantallas

| Pestaña | Contenido |
|---|---|
| Inicio | Estado de mi membresía (vigente, por vencer, vencida, pendiente de vincular), noticias oficiales con comentarios y me gusta, avisos sin leer |
| Clases | Horario por sede y día; reservar y cancelar; mis reservas. Clases personalizadas: instructores, franjas, solicitar y cancelar. Instructor: mis franjas y solicitudes |
| Comunidad | Publicaciones, comentarios, me gusta, amistades, buscar miembros, bloquear y reportar |
| Avisos | Bandeja con "leído" y preferencias de correo por grupo |
| Perfil | Mis datos, cambiar contraseña, mis compras en línea, comprar membresía, cerrar sesión |

Personal con `news.publish`: botón "Publicar noticia" en Inicio.

## 6. Conexión con el backend

- La dirección del backend va en `EXPO_PUBLIC_API_URL`. En desarrollo es la IP
  del computador en la red Wi-Fi (por ejemplo `http://192.168.0.17:8081`), no
  `localhost`: el celular es otro equipo.
- Windows debe permitir conexiones entrantes al puerto 8081 solo en redes
  privadas (regla de firewall).
- Para que los enlaces de pago abran en el celular, el backend usa
  `PAYMENTS_PUBLIC_BASE_URL` con la misma IP.
- `http` solo en desarrollo. Fuera de la red local, siempre `https`.

## 7. Sesión y seguridad

- El token de renovación se guarda en `expo-secure-store` (Keychain). El token
  de acceso vive solo en memoria.
- Si el backend responde 401, la app renueva la sesión **una vez** y repite la
  petición. Si la renovación falla, vuelve a la pantalla de inicio de sesión.
- Cerrar sesión llama a `POST /api/v1/auth/logout` y borra el token guardado.
- Nunca se escriben tokens, contraseñas ni datos personales en los registros
  ni en almacenamiento sin cifrar.
- Los permisos los decide el backend; ocultar un botón es solo comodidad.
- Los mensajes de error vienen del campo `detail` de Problem Details.

## 8. Marca por gimnasio

Nombre, colores, ícono e identificador de la app salen de la configuración
(`app.config.ts` y un archivo de marca), nunca del código de las pantallas. Un
solo código para todos los gimnasios (ADR 0002).

## 9. Cambios que pide el backend (decisión del 2026-12-15)

1. **Noticias del gimnasio: se mantiene el tope de 20 por cuenta al día.** Se
   evaluó quitarlo para que el gimnasio publique sin límite, pero se decidió
   conservarlo: si roban una cuenta de administrador, el daño queda acotado.
   El gimnasio puede publicar desde varias cuentas con `news.publish`.
2. **Fotos** en noticias y publicaciones (y foto de perfil). En desarrollo se
   guardan en el disco del backend, detrás de una interfaz de almacenamiento
   que permite cambiar luego a un servicio en la nube **verificado como
   gratuito**. Controles: solo JPEG/PNG/WebP comprobados por su contenido,
   tamaño máximo, imagen recodificada sin datos de ubicación (EXIF), y acceso
   solo con sesión. La app reduce la foto antes de subirla.

## 10. Fuera de alcance de esta etapa

- **Notificaciones push**: exigen una compilación propia (no funcionan en Expo
  Go) y, en iPhone, la cuenta de desarrollador de Apple, que es de pago.
- Publicación en las tiendas (Etapa 16 o posterior, con las cuentas del gimnasio).
- Funciones de recepción y administración (Etapa 13, web).

## 11. Tareas

| Tarea | Contenido |
|---|---|
| 12.1 | Este diseño |
| 12.2 | Proyecto base en `mobile/` y primera conexión desde el iPhone (lista de sedes) |
| 12.3 | Cuenta: registro, verificación, inicio y cierre de sesión, renovación, recuperar contraseña |
| 12.4 | Inicio: membresía, noticias y avisos sin leer; publicar noticias (personal con `news.publish`) |
| 12.5a | Clases grupales: horario de 7 días por sede y día, reservar, cancelar y mis reservas |
| 12.5b | Clases personalizadas: instructores, franjas, solicitar, cancelar y calificar. Instructor: mis franjas y solicitudes |
| 12.6 | Comunidad |
| 12.7 | Fotos: backend (almacenamiento, validación) y app (subir y mostrar) |
| 12.8 | Avisos, preferencias y compra de membresía en línea |
| 12.9 | Cierre: pruebas, documentación, PR |
