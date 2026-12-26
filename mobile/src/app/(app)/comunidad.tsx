import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';

/** Se construye en la Tarea 12.6. */
export default function CommunityScreen() {
  return (
    <Screen>
      <Notice kind="info" text="Aquí estarán las publicaciones de los miembros, tus amistades y los comentarios. Próximamente." />
    </Screen>
  );
}
