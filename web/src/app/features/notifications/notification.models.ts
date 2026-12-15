/** Notificación del usuario autenticado (RF-27). */
export interface AppNotification {
  id: string;
  channel: string;
  type: string;
  title: string;
  body: string;
  status: string;
  /** Ya la abrió el usuario. */
  read: boolean;
  /** Ruta del portal donde se atiende (p. ej. «/permits»); nula si solo informa. */
  link: string | null;
  createdAt: string;
}
