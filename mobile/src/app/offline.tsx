import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';
import { useAuth } from '@/auth/AuthProvider';

/** Hay una sesion guardada, pero el servidor no responde: se puede reintentar sin perderla. */
export default function OfflineScreen() {
  const { retry, signOut } = useAuth();
  return (
    <Screen title="Sin conexión">
      <Notice
        kind="info"
        text="No pudimos conectar con el servidor para recuperar tu sesión. Revisa tu internet e inténtalo de nuevo."
      />
      <Button title="Reintentar" onPress={retry} />
      <Button title="Cerrar sesión en este dispositivo" variant="link" onPress={() => void signOut()} />
    </Screen>
  );
}
