import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';

/** Se construye en la Tarea 12.8. */
export default function NoticesScreen() {
  return (
    <Screen>
      <Notice kind="info" text="Aquí verás tus avisos: membresía, clases y comunidad. Próximamente." />
    </Screen>
  );
}
