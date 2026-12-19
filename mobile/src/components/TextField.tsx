import { StyleSheet, Text, TextInput, type TextInputProps, View } from 'react-native';

import { brand } from '@/config/brand';

type Props = TextInputProps & { label: string; error?: string; hint?: string };

export function TextField({ label, error, hint, style, ...input }: Props) {
  return (
    <View style={styles.field}>
      <Text style={styles.label}>{label}</Text>
      <TextInput
        accessibilityLabel={label}
        placeholderTextColor={brand.colors.muted}
        style={[styles.input, error !== undefined && styles.inputError, style]}
        {...input}
      />
      {error !== undefined ? (
        <Text style={styles.error}>{error}</Text>
      ) : (
        hint !== undefined && <Text style={styles.hint}>{hint}</Text>
      )}
    </View>
  );
}

const styles = StyleSheet.create({
  field: { gap: 6 },
  label: { fontSize: 14, fontWeight: '600', color: brand.colors.text },
  input: {
    borderWidth: 1,
    borderColor: brand.colors.border,
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 12,
    fontSize: 16,
    backgroundColor: '#fff',
    color: brand.colors.text,
  },
  inputError: { borderColor: brand.colors.error },
  error: { color: brand.colors.error, fontSize: 13 },
  hint: { color: brand.colors.muted, fontSize: 13 },
});
