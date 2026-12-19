import * as SecureStore from 'expo-secure-store';

/**
 * Token de renovacion en el Keychain del iPhone (Keystore en Android), como
 * pide el Diseno 04. "Solo este dispositivo y desbloqueado": no viaja en las
 * copias de seguridad de iCloud ni se lee con el telefono bloqueado.
 */
const KEY = 'gym.refresh_token';
const OPTIONS: SecureStore.SecureStoreOptions = {
  keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY,
};

export function readRefreshToken(): Promise<string | null> {
  return SecureStore.getItemAsync(KEY, OPTIONS);
}

export function saveRefreshToken(token: string): Promise<void> {
  return SecureStore.setItemAsync(KEY, token, OPTIONS);
}

export function clearRefreshToken(): Promise<void> {
  return SecureStore.deleteItemAsync(KEY, OPTIONS);
}
