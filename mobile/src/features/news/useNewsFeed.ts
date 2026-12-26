import { useInfiniteQuery } from '@tanstack/react-query';

import { listNews } from '@/api/news';
import { queryKeys } from '@/api/queryKeys';

/** Noticias del gimnasio, de 20 en 20. La comparten el inicio y el detalle (mismo cache). */
export function useNewsFeed() {
  return useInfiniteQuery({
    queryKey: queryKeys.news,
    queryFn: ({ pageParam }) => listNews(pageParam),
    initialPageParam: null as string | null,
    getNextPageParam: (last) => last.nextCursor ?? undefined,
  });
}
