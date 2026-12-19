import { StyleSheet, Text, View } from 'react-native';

import { brand } from '@/config/brand';

type Kind = 'error' | 'success' | 'info';

/** Mensaje destacado (error del servidor, confirmacion o explicacion). */
export function Notice({ kind, text }: { kind: Kind; text: string }) {
  return (
    <View style={[styles.box, styles[kind]]} accessibilityRole={kind === 'error' ? 'alert' : 'text'}>
      <Text style={[styles.text, { color: COLORS[kind] }]}>{text}</Text>
    </View>
  );
}

const COLORS: Record<Kind, string> = {
  error: brand.colors.error,
  success: brand.colors.success,
  info: brand.colors.info,
};

const styles = StyleSheet.create({
  box: { borderRadius: 10, padding: 12 },
  error: { backgroundColor: brand.colors.errorSurface },
  success: { backgroundColor: brand.colors.successSurface },
  info: { backgroundColor: brand.colors.infoSurface },
  text: { fontSize: 15, lineHeight: 21 },
});
