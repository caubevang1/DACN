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
  createdAt: string;
};

/** Register, login and refresh response */
export type AuthResponse = {
  accessToken: string;
  tokenType: "Bearer";
  expiresIn: number;
  user: User;
};
