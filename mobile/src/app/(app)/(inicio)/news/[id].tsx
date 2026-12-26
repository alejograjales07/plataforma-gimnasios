import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { useLocalSearchParams } from 'expo-router';
import { useState } from 'react';
import { ActivityIndicator, Alert, FlatList, KeyboardAvoidingView, Platform, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';

import { messageOf } from '@/api/errors';
import { type CommentView, commentNews, deleteComment, listNewsComments } from '@/api/news';
import { queryKeys } from '@/api/queryKeys';
import { Button } from '@/components/Button';
import { Notice } from '@/components/Notice';
import { brand } from '@/config/brand';
import { NewsCard } from '@/features/news/NewsCard';
import { useNewsFeed } from '@/features/news/useNewsFeed';
import { useNewsLike } from '@/features/news/useNewsLike';
import { formatDateTime } from '@/lib/format';

const MAX_COMMENT = 500;

export default function NewsDetailScreen() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const queryClient = useQueryClient();
  const like = useNewsLike();
  const [text, setText] = useState('');
  const [error, setError] = useState<string | null>(null);

  // La noticia sale de la misma lista del inicio (no hay un endpoint de una sola noticia).
  const feed = useNewsFeed();
  const item = feed.data?.pages.flatMap((page) => page.items).find((news) => news.id === id);

  const comments = useInfiniteQuery({
    queryKey: queryKeys.newsComments(id),
    queryFn: ({ pageParam }) => listNewsComments(id, pageParam),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });

  const send = useMutation({
    mutationFn: (body: string) => commentNews(id, body),
    onSuccess: () => {
      setText('');
      setError(null);
      void queryClient.invalidateQueries({ queryKey: queryKeys.newsComments(id) });
      void queryClient.invalidateQueries({ queryKey: queryKeys.news });
    },
    onError: (cause) => setError(messageOf(cause)),
  });

  const remove = useMutation({
    mutationFn: (commentId: string) => deleteComment(commentId),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: queryKeys.newsComments(id) });
      void queryClient.invalidateQueries({ queryKey: queryKeys.news });
    },
    onError: (cause) => Alert.alert('No se pudo borrar', messageOf(cause)),
  });

  function confirmDelete(comment: CommentView) {
    Alert.alert('Borrar comentario', '¿Seguro que quieres borrarlo?', [
      { text: 'Cancelar', style: 'cancel' },
      { text: 'Borrar', style: 'destructive', onPress: () => remove.mutate(comment.id) },
    ]);
  }

  function submit() {
    const body = text.trim();
    if (body === '') {
      setError('Escribe algo para comentar.');
      return;
    }
    send.mutate(body);
  }

  if (item === undefined && feed.isPending) {
    return <ActivityIndicator style={styles.center} />;
  }
  if (item === undefined) {
    return (
      <View style={styles.center}>
        <Notice kind="info" text="Esta noticia ya no está disponible. Vuelve al inicio y actualiza la lista." />
      </View>
    );
  }

  const list = comments.data?.pages.flatMap((page) => page.items) ?? [];

  return (
    <KeyboardAvoidingView
      style={styles.flex}
      behavior={Platform.OS === 'ios' ? 'padding' : undefined}
      keyboardVerticalOffset={Platform.OS === 'ios' ? 100 : 0}>
      <FlatList
        style={styles.flex}
        contentContainerStyle={styles.content}
        data={list}
        keyExtractor={(comment) => comment.id}
        ListHeaderComponent={
          <View style={styles.header}>
            <NewsCard
              item={item}
              full
              onToggleLike={() => like.mutate({ newsId: item.id, liked: !item.likedByMe })}
              likeBusy={like.isPending}
            />
            <Text style={styles.section}>Comentarios</Text>
            {comments.isPending && <ActivityIndicator />}
            {comments.isError && <Notice kind="error" text={messageOf(comments.error)} />}
            {comments.isSuccess && list.length === 0 && <Text style={styles.muted}>Sé el primero en comentar.</Text>}
          </View>
        }
        renderItem={({ item: comment }) => (
          <View style={styles.comment}>
            <View style={styles.commentHead}>
              <Text style={styles.author}>{comment.authorAlias}</Text>
              <Text style={styles.muted}>{formatDateTime(comment.createdAt)}</Text>
            </View>
            <Text style={styles.body}>{comment.body}</Text>
            {comment.canDelete && (
              <Pressable onPress={() => confirmDelete(comment)} accessibilityRole="button" hitSlop={8}>
                <Text style={styles.delete}>Borrar</Text>
              </Pressable>
            )}
          </View>
        )}
        onEndReached={() => {
          if (comments.hasNextPage && !comments.isFetchingNextPage) {
            void comments.fetchNextPage();
          }
        }}
        onEndReachedThreshold={0.5}
      />
      <View style={styles.composer}>
        {error !== null && <Text style={styles.error}>{error}</Text>}
        <TextInput
          style={styles.input}
          value={text}
          onChangeText={setText}
          placeholder="Escribe un comentario"
          placeholderTextColor={brand.colors.muted}
          multiline
          maxLength={MAX_COMMENT}
          accessibilityLabel="Comentario"
        />
        <Button title="Comentar" onPress={submit} loading={send.isPending} />
      </View>
    </KeyboardAvoidingView>
  );
}

const styles = StyleSheet.create({
  flex: { flex: 1, backgroundColor: brand.colors.background },
  center: { flex: 1, padding: 20, backgroundColor: brand.colors.background },
  content: { padding: 16, gap: 10 },
  header: { gap: 12, marginBottom: 4 },
  section: { fontSize: 18, fontWeight: '700', color: brand.colors.text },
  muted: { color: brand.colors.muted, fontSize: 13 },
  comment: { backgroundColor: '#fff', borderRadius: 10, padding: 12, gap: 4 },
  commentHead: { flexDirection: 'row', justifyContent: 'space-between', gap: 8 },
  author: { fontWeight: '700', color: brand.colors.text },
  body: { fontSize: 15, lineHeight: 21, color: brand.colors.text },
  delete: { color: brand.colors.error, fontSize: 13, marginTop: 4 },
  composer: { padding: 12, gap: 8, borderTopWidth: 1, borderTopColor: brand.colors.border, backgroundColor: '#fff' },
  input: {
    minHeight: 44,
    maxHeight: 120,
    borderWidth: 1,
    borderColor: brand.colors.border,
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 16,
    color: brand.colors.text,
  },
  error: { color: brand.colors.error, fontSize: 13 },
});
