import { apiDelete, apiGet, apiPost, apiPut } from './client';

export type NewsItem = {
  id: string;
  title: string;
  body: string;
  publisher: string;
  branchId: string | null;
  branchName: string | null;
  source: 'MANUAL' | 'CLASS_OPENED';
  status: string;
  createdAt: string;
  likes: number;
  comments: number;
  likedByMe: boolean;
};

export type NewsPage = { items: NewsItem[]; nextCursor: string | null };

export type CommentView = {
  id: string;
  authorAlias: string;
  body: string;
  createdAt: string;
  mine: boolean;
  canDelete: boolean;
};

export type CommentPage = { items: CommentView[]; nextCursor: string | null };

export type LikeView = { likes: number; likedByMe: boolean };

function withCursor(path: string, cursor: string | null): string {
  return cursor === null ? path : `${path}?cursor=${encodeURIComponent(cursor)}`;
}

export function listNews(cursor: string | null): Promise<NewsPage> {
  return apiGet<NewsPage>(withCursor('/api/v1/news', cursor));
}

export function setNewsLike(newsId: string, liked: boolean): Promise<LikeView> {
  const path = `/api/v1/news/${encodeURIComponent(newsId)}/like`;
  return liked ? apiPut<LikeView>(path) : apiDelete<LikeView>(path);
}

export function listNewsComments(newsId: string, cursor: string | null): Promise<CommentPage> {
  return apiGet<CommentPage>(withCursor(`/api/v1/news/${encodeURIComponent(newsId)}/comments`, cursor));
}

export function commentNews(newsId: string, body: string): Promise<CommentView> {
  return apiPost<CommentView>(`/api/v1/news/${encodeURIComponent(newsId)}/comments`, { body });
}

export function deleteComment(commentId: string): Promise<void> {
  return apiDelete<void>(`/api/v1/comments/${encodeURIComponent(commentId)}`);
}

/** Solo personal con news.publish (el backend lo exige). Sede opcional, como etiqueta. */
export function publishNews(title: string, body: string, branchId: string | null): Promise<NewsItem> {
  return apiPost<NewsItem>('/api/v1/admin/news', { title, body, branchId });
}
