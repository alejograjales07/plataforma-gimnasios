import { Pressable, StyleSheet, Text } from 'react-native';

import { brand } from '@/config/brand';

/** Boton pequeño para elegir una opcion (sede, dia...). */
export function Chip({ label, selected, onPress }: { label: string; selected: boolean; onPress: () => void }) {
  return (
    <Pressable
      onPress={onPress}
      accessibilityRole="radio"
      accessibilityState={{ selected }}
      style={[styles.chip, selected && styles.chipSelected]}>
      <Text style={[styles.text, selected && styles.textSelected]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  chip: {
    paddingVertical: 8,
    paddingHorizontal: 12,
    borderRadius: 16,
    borderWidth: 1,
    borderColor: brand.colors.border,
    backgroundColor: '#fff',
  },
  chipSelected: { backgroundColor: brand.colors.primary, borderColor: brand.colors.primary },
  text: { color: brand.colors.text },
  textSelected: { color: brand.colors.primaryText, fontWeight: '600' },
});
