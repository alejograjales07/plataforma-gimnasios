/**
 * Errores de la API en un solo formato para las pantallas.
 * El backend responde Problem Details (RFC 9457) con un campo `code` estable
 * (Diseno 05); el texto para la persona va en `detail`.
 */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    readonly detail: string,
    /** Errores por campo (VALIDATION_FAILED): nombre del campo -> mensaje. */
    readonly fieldErrors: Readonly<Record<string, string>> = {},
  ) {
    super(detail);
    this.name = 'ApiError';
  }
}

/** status 0 = no hubo respuesta (sin red, backend apagado, tiempo agotado). */
export const NETWORK_ERROR = 'NETWORK_ERROR';
export const TIMEOUT_ERROR = 'TIMEOUT';

type ProblemDetails = { code?: unknown; detail?: unknown; title?: unknown; errors?: unknown };

function fieldErrorsOf(errors: unknown): Record<string, string> {
  const result: Record<string, string> = {};
  if (Array.isArray(errors)) {
    for (const item of errors) {
      if (typeof item === 'object' && item !== null) {
        const { field, message } = item as { field?: unknown; message?: unknown };
        if (typeof field === 'string' && typeof message === 'string' && !(field in result)) {
          result[field] = message;
        }
      }
    }
  }
  return result;
}

/** Convierte una respuesta con error en ApiError, aunque el cuerpo no sea JSON. */
export function toApiError(status: number, body: unknown): ApiError {
  const problem = (typeof body === 'object' && body !== null ? body : {}) as ProblemDetails;
  const code = typeof problem.code === 'string' ? problem.code : `HTTP_${status}`;
  const detail =
    typeof problem.detail === 'string' && problem.detail.trim() !== ''
      ? problem.detail
      : typeof problem.title === 'string' && problem.title.trim() !== ''
        ? problem.title
        : 'Ocurrió un error inesperado. Inténtalo de nuevo.';
  return new ApiError(status, code, detail, fieldErrorsOf(problem.errors));
}

/** Mensaje para mostrar, sea cual sea el error. */
export function messageOf(error: unknown): string {
  if (error instanceof ApiError) {
    return error.detail;
  }
  return 'Ocurrió un error inesperado. Inténtalo de nuevo.';
}
