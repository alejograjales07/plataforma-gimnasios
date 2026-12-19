# App móvil

App para miembros e instructores del gimnasio (iPhone y Android), hecha con
Expo, TypeScript y Expo Router. Consume la API del backend de este repositorio.
Diseño: [Diseño 11](../docs/diseno/11-app-movil.md).

## Requisitos

- Node.js 22.13 o mayor.
- **Expo Go** en el celular (gratis, App Store o Play Store).
- El celular y el computador en la **misma red Wi-Fi**.

## Primera vez

```powershell
cd mobile
npm install
Copy-Item .env.example .env.local
notepad .env.local      # pon la IP de tu computador (ipconfig)
```

## Ejecutar

1. Arranca el backend (perfil `local`, puerto 8081).
2. En otra ventana:
   ```powershell
   cd mobile
   npm start
   ```
   Expo usa el puerto **8082** (el 8081 es del backend).
3. Escanea el código QR con la cámara del iPhone y ábrelo en Expo Go.

## Comprobaciones

```powershell
npm test            # pruebas
npm run typecheck   # tipos de TypeScript
npx expo lint       # estilo del código
```

## Notas

- `EXPO_PUBLIC_*` queda dentro de la app: nunca se ponen secretos ahí.
- Las notificaciones push no funcionan en Expo Go (ver Diseño 11, sección 10).
