import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, StyleSheet, Switch, Text, View } from 'react-native';

import { type DocumentType, register } from '@/api/auth';
import { ApiError, messageOf } from '@/api/errors';
import { type FieldErrors, hasErrors, MIN_PASSWORD_LENGTH, type RegisterForm, validateRegister } from '@/auth/validation';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { brand, DATA_POLICY_VERSION } from '@/config/brand';

const DOCUMENT_TYPES: { value: DocumentType; label: string }[] = [
  { value: 'CC', label: 'C.C.' },
  { value: 'CE', label: 'C.E.' },
  { value: 'PA', label: 'Pasaporte' },
  { value: 'PPT', label: 'PPT' },
];

const EMPTY: RegisterForm = {
  firstNames: '',
  lastNames: '',
  documentType: 'CC',
  documentNumber: '',
  birthDate: '',
  phone: '',
  alias: '',
  email: '',
  password: '',
  passwordConfirm: '',
  acceptPolicy: false,
};

export default function RegisterScreen() {
  const [form, setForm] = useState<RegisterForm>(EMPTY);
  const [errors, setErrors] = useState<FieldErrors<keyof RegisterForm>>({});
  const [serverError, setServerError] = useState<string | null>(null);
  const [sending, setSending] = useState(false);

  function set<K extends keyof RegisterForm>(key: K, value: RegisterForm[K]) {
    setForm((current) => ({ ...current, [key]: value }));
    setErrors((current) => ({ ...current, [key]: undefined }));
  }

  async function submit() {
    const found = validateRegister(form);
    setErrors(found);
    setServerError(null);
    if (hasErrors(found)) {
      setServerError('Revisa los campos marcados.');
      return;
    }
    setSending(true);
    try {
      await register({
        email: form.email.trim(),
        password: form.password,
        firstNames: form.firstNames.trim(),
        lastNames: form.lastNames.trim(),
        documentType: form.documentType,
        documentNumber: form.documentNumber.trim(),
        birthDate: form.birthDate.trim(),
        phone: form.phone.trim() === '' ? null : form.phone.trim(),
        alias: form.alias.trim(),
        acceptedPolicyVersion: DATA_POLICY_VERSION,
      });
      // Respuesta neutra: no revela si el correo o el documento ya existian.
      router.replace({ pathname: '/verify-email', params: { email: form.email.trim(), justRegistered: '1' } });
    } catch (cause) {
      if (cause instanceof ApiError) {
        setErrors((current) => ({ ...current, ...cause.fieldErrors }));
        if (cause.code === 'ALIAS_TAKEN' || cause.code === 'ALIAS_NOT_ALLOWED') {
          setErrors((current) => ({ ...current, alias: cause.detail }));
        }
      }
      setServerError(messageOf(cause));
      setSending(false);
    }
  }

  return (
    <Screen subtitle="Con tu cuenta podrás ver tu membresía, reservar clases y participar en la comunidad del gimnasio.">
      {serverError !== null && <Notice kind="error" text={serverError} />}

      <TextField label="Nombres" value={form.firstNames} onChangeText={(v) => set('firstNames', v)} error={errors.firstNames} autoComplete="given-name" textContentType="givenName" />
      <TextField label="Apellidos" value={form.lastNames} onChangeText={(v) => set('lastNames', v)} error={errors.lastNames} autoComplete="family-name" textContentType="familyName" />

      <View style={styles.field}>
        <Text style={styles.label}>Tipo de documento</Text>
        <View style={styles.segments}>
          {DOCUMENT_TYPES.map((type) => {
            const selected = form.documentType === type.value;
            return (
              <Pressable
                key={type.value}
                onPress={() => set('documentType', type.value)}
                accessibilityRole="radio"
                accessibilityState={{ selected }}
                style={[styles.segment, selected && styles.segmentSelected]}>
                <Text style={[styles.segmentText, selected && styles.segmentTextSelected]}>{type.label}</Text>
              </Pressable>
            );
          })}
        </View>
      </View>
      <TextField
        label="Número de documento"
        value={form.documentNumber}
        onChangeText={(v) => set('documentNumber', v)}
        error={errors.documentNumber}
        autoCapitalize="characters"
        hint="Es privado: solo lo ve el gimnasio para vincular tu cuenta."
      />
      <TextField
        label="Fecha de nacimiento"
        value={form.birthDate}
        onChangeText={(v) => set('birthDate', v)}
        error={errors.birthDate}
        placeholder="AAAA-MM-DD"
        keyboardType="numbers-and-punctuation"
        autoComplete="birthdate-full"
      />
      <TextField
        label="Teléfono (opcional)"
        value={form.phone}
        onChangeText={(v) => set('phone', v)}
        error={errors.phone}
        placeholder="+573001234567"
        keyboardType="phone-pad"
        autoComplete="tel"
        textContentType="telephoneNumber"
      />
      <TextField
        label="Alias"
        value={form.alias}
        onChangeText={(v) => set('alias', v)}
        error={errors.alias}
        autoCapitalize="none"
        autoCorrect={false}
        hint="Es tu nombre público en la comunidad."
      />
      <TextField
        label="Correo"
        value={form.email}
        onChangeText={(v) => set('email', v)}
        error={errors.email}
        autoCapitalize="none"
        autoComplete="email"
        keyboardType="email-address"
        textContentType="username"
      />
      <TextField
        label="Contraseña"
        value={form.password}
        onChangeText={(v) => set('password', v)}
        error={errors.password}
        secureTextEntry
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="new-password"
        textContentType="newPassword"
        hint={`Al menos ${MIN_PASSWORD_LENGTH} caracteres. Una frase fácil de recordar, sin tu correo ni tu alias.`}
      />
      <TextField
        label="Repite la contraseña"
        value={form.passwordConfirm}
        onChangeText={(v) => set('passwordConfirm', v)}
        error={errors.passwordConfirm}
        secureTextEntry
        autoCapitalize="none"
        autoCorrect={false}
        autoComplete="new-password"
        textContentType="newPassword"
      />

      <View style={styles.policy}>
        <Switch
          value={form.acceptPolicy}
          onValueChange={(v) => set('acceptPolicy', v)}
          accessibilityLabel="Acepto la política de tratamiento de datos"
        />
        <Text style={styles.policyText}>
          Acepto la política de tratamiento de datos personales (versión {DATA_POLICY_VERSION}).
        </Text>
      </View>
      {errors.acceptPolicy !== undefined && <Text style={styles.error}>{errors.acceptPolicy}</Text>}

      <Button title="Crear cuenta" onPress={() => void submit()} loading={sending} />
    </Screen>
  );
}

const styles = StyleSheet.create({
  field: { gap: 6 },
  label: { fontSize: 14, fontWeight: '600', color: brand.colors.text },
  segments: { flexDirection: 'row', gap: 8, flexWrap: 'wrap' },
  segment: {
    paddingVertical: 10,
    paddingHorizontal: 14,
    borderRadius: 10,
    borderWidth: 1,
    borderColor: brand.colors.border,
    backgroundColor: '#fff',
  },
  segmentSelected: { backgroundColor: brand.colors.primary, borderColor: brand.colors.primary },
  segmentText: { color: brand.colors.text, fontWeight: '600' },
  segmentTextSelected: { color: brand.colors.primaryText },
  policy: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  policyText: { flex: 1, color: brand.colors.text, lineHeight: 20 },
  error: { color: brand.colors.error, fontSize: 13 },
});
