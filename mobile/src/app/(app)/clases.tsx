import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';

/** Se construye en la Tarea 12.5. */
export default function ClassesScreen() {
  return (
    <Screen>
      <Notice kind="info" text="Aquí podrás ver el horario de clases, reservar y agendar clases personalizadas. Próximamente." />
    </Screen>
  );
}
