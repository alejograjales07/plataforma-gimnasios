import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { router } from 'expo-router';
import { useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { listBranches } from '@/api/branches';
import { ApiError, messageOf } from '@/api/errors';
import { publishNews } from '@/api/news';
import { queryKeys } from '@/api/queryKeys';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { Screen } from '@/components/Screen';
import { TextField } from '@/components/TextField';
import { brand } from '@/config/brand';

const MAX_TITLE = 120;
const MAX_BODY = 2000;

/** Publicar una noticia oficial (personal con news.publish; maximo 20 por cuenta al dia). */
export default function PublishNewsScreen() {
  const queryClient = useQueryClient();
  const branches = useQuery({ queryKey: queryKeys.branches, queryFn: listBranches });
  const [title, setTitle] = useState('');
  const [body, setBody] = useState('');
  const [branchId, setBranchId] = useState<string | null>(null);
  const [errors, setErrors] = useState<{ title?: string; body?: string }>({});
  const [serverError, setServerError] = useState<string | null>(null);

  const publish = useMutation({
    mutationFn: () => publishNews(title.trim(), body.trim(), branchId),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.news });
      router.back();
    },
    onError: (cause) => {
      if (cause instanceof ApiError) {
        setErrors({ title: cause.fieldErrors.title, body: cause.fieldErrors.body });
      }
      setServerError(messageOf(cause));
    },
  });

  function submit() {
    const found = {
      title: title.trim() === '' ? 'Escribe un título.' : undefined,
      body: body.trim() === '' ? 'Escribe el texto de la noticia.' : undefined,
    };
    setErrors(found);
    setServerError(null);
    if (found.title === undefined && found.body === undefined) {
      publish.mutate();
    }
  }

  return (
    <Screen subtitle="La noticia aparece en el inicio de todos los miembros. Puedes retirarla después si hace falta.">
      {serverError !== null && <Notice kind="error" text={serverError} />}
      <TextField
        label="Título"
        value={title}
        onChangeText={setTitle}
        error={errors.title}
        maxLength={MAX_TITLE}
        hint={`${title.length}/${MAX_TITLE}`}
      />
      <TextField
        label="Texto"
        value={body}
        onChangeText={setBody}
        error={errors.body}
        multiline
        maxLength={MAX_BODY}
        style={styles.body}
        textAlignVertical="top"
        hint={`${body.length}/${MAX_BODY}`}
      />
      <View style={styles.field}>
        <Text style={styles.label}>Sede (opcional)</Text>
        <View style={styles.chips}>
          <Chip label="Todas" selected={branchId === null} onPress={() => setBranchId(null)} />
          {branches.data?.map((branch) => (
            <Chip
              key={branch.id}
              label={branch.name}
              selected={branchId === branch.id}
              onPress={() => setBranchId(branch.id)}
            />
          ))}
        </View>
      </View>
      <Button title="Publicar" onPress={submit} loading={publish.isPending} />
    </Screen>
  );
}

function Chip({ label, selected, onPress }: { label: string; selected: boolean; onPress: () => void }) {
  return (
    <Pressable
      onPress={onPress}
      accessibilityRole="radio"
      accessibilityState={{ selected }}
      style={[styles.chip, selected && styles.chipSelected]}>
      <Text style={[styles.chipText, selected && styles.chipTextSelected]}>{label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  body: { minHeight: 160 },
  field: { gap: 6 },
  label: { fontSize: 14, fontWeight: '600', color: brand.colors.text },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: 8 },
  chip: {
    paddingVertical: 8,
    paddingHorizontal: 12,
    borderRadius: 16,
    borderWidth: 1,
    borderColor: brand.colors.border,
    backgroundColor: '#fff',
  },
  chipSelected: { backgroundColor: brand.colors.primary, borderColor: brand.colors.primary },
  chipText: { color: brand.colors.text },
  chipTextSelected: { color: brand.colors.primaryText, fontWeight: '600' },
});
