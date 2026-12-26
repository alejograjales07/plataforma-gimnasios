import { type InfiniteData, useMutation, useQueryClient } from '@tanstack/react-query';

import { type NewsPage, setNewsLike } from '@/api/news';
import { queryKeys } from '@/api/queryKeys';

/** Dar o quitar "me gusta" a una noticia y actualizar la lista con la respuesta del servidor. */
export function useNewsLike() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ newsId, liked }: { newsId: string; liked: boolean }) => setNewsLike(newsId, liked),
    onSuccess: (result, { newsId }) => {
      queryClient.setQueryData<InfiniteData<NewsPage>>(queryKeys.news, (old) =>
        old === undefined
          ? old
          : {
              ...old,
              pages: old.pages.map((page) => ({
                ...page,
                items: page.items.map((item) =>
                  item.id === newsId ? { ...item, likes: result.likes, likedByMe: result.likedByMe } : item,
                ),
              })),
            },
      );
    },
  });
}
