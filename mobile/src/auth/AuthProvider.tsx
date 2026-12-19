import { useQuery, useQueryClient } from '@tanstack/react-query';
import { createContext, type ReactNode, use, useCallback, useEffect, useMemo } from 'react';

import { type CurrentUser, getMe, login, logout } from '@/api/auth';
import { ApiError, NETWORK_ERROR } from '@/api/errors';

import { endSession, onSessionExpired, refreshSession, startSession } from './session';

/**
 * loading = revisando si hay una sesion guardada; unavailable = hay una sesion
 * guardada pero no se pudo hablar con el servidor (se puede reintentar).
 */
export type AuthStatus = 'loading' | 'signedOut' | 'signedIn' | 'unavailable';

type AuthContextValue = {
  status: AuthStatus;
  user: CurrentUser | null;
  signIn: (email: string, password: string) => Promise<void>;
  signOut: () => Promise<void>;
  retry: () => void;
};

const SESSION_KEY = ['session'] as const;

const AuthContext = createContext<AuthContextValue | null>(null);

/** Al abrir la app: si hay un token guardado, se renueva y se pregunta quien soy. */
async function restoreSession(): Promise<CurrentUser | null> {
  const result = await refreshSession();
  if (result === 'invalid') {
    return null;
  }
  if (result === 'unavailable') {
    throw new ApiError(0, NETWORK_ERROR, 'No pudimos conectar con el servidor para recuperar tu sesión.');
  }
  return getMe();
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const session = useQuery({
    queryKey: SESSION_KEY,
    queryFn: restoreSession,
    retry: false,
    staleTime: Infinity,
    gcTime: Infinity,
  });

  /** Borra los datos de la persona anterior y marca "sin sesion". */
  const forgetUser = useCallback(() => {
    queryClient.removeQueries({ predicate: (query) => query.queryKey[0] !== SESSION_KEY[0] });
    queryClient.setQueryData(SESSION_KEY, null);
  }, [queryClient]);

  useEffect(() => onSessionExpired(forgetUser), [forgetUser]);

  const signIn = useCallback(
    async (email: string, password: string) => {
      const tokens = await login(email.trim(), password);
      await startSession(tokens);
      try {
        queryClient.setQueryData(SESSION_KEY, await getMe());
      } catch (error) {
        await endSession();
        throw error;
      }
    },
    [queryClient],
  );

  const signOut = useCallback(async () => {
    try {
      await logout();
    } catch {
      // Sin red o sesion ya vencida: igual se borra en este dispositivo.
    }
    await endSession();
    forgetUser();
  }, [forgetUser]);

  const value = useMemo<AuthContextValue>(() => {
    let status: AuthStatus;
    if (session.isPending) {
      status = 'loading';
    } else if (session.isError) {
      status = 'unavailable';
    } else {
      status = session.data === null ? 'signedOut' : 'signedIn';
    }
    return {
      status,
      user: session.data ?? null,
      signIn,
      signOut,
      retry: () => void session.refetch(),
    };
  }, [session, signIn, signOut]);

  return <AuthContext value={value}>{children}</AuthContext>;
}

export function useAuth(): AuthContextValue {
  const value = use(AuthContext);
  if (value === null) {
    throw new Error('useAuth debe usarse dentro de <AuthProvider>.');
  }
  return value;
}
