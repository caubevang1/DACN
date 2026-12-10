/** Signed-in user (GET /api/me) */
export type User = {
  id: number;
  email: string;
  displayName: string;
  phone: string | null;
  role: "USER" | "ADMIN";
  /** Owns at least one venue */
  owner: boolean;
  telegramLinked: boolean;
  /** @username of the linked Telegram chat, when Telegram sent one */
  telegramUsername: string | null;
  /** null until the password is first changed or reset */
  passwordChangedAt: string | null;
  createdAt: string;
};

/** Register, login and refresh response */
export type AuthResponse = {
  accessToken: string;
  tokenType: "Bearer";
  expiresIn: number;
  user: User;
};
