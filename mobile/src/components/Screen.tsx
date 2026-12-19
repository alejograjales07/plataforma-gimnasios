import type { ReactNode } from 'react';
import { KeyboardAvoidingView, Platform, ScrollView, StyleSheet, Text } from 'react-native';

import { brand } from '@/config/brand';

/** Contenedor de pantallas con formulario: se desplaza y no queda tapado por el teclado. */
export function Screen({ title, subtitle, children }: { title?: string; subtitle?: string; children: ReactNode }) {
  return (
    <KeyboardAvoidingView style={styles.flex} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <ScrollView
        style={styles.flex}
        contentContainerStyle={styles.content}
        keyboardShouldPersistTaps="handled"
        contentInsetAdjustmentBehavior="automatic">
        {title !== undefined && <Text style={styles.title}>{title}</Text>}
        {subtitle !== undefined && <Text style={styles.subtitle}>{subtitle}</Text>}
        {children}
      </ScrollView>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1, backgroundColor: brand.colors.background },
  content: { padding: 20, gap: 14, paddingBottom: 48 },
  title: { fontSize: 26, fontWeight: '700', color: brand.colors.text },
  subtitle: { fontSize: 15, color: brand.colors.muted, lineHeight: 21 },
});
