/** Người dùng đang đăng nhập (GET /api/me) */
export type User = {
  id: number;
  email: string;
  displayName: string;
  phone: string | null;
  role: "USER" | "ADMIN";
  /** Sở hữu ít nhất một quán */
  owner: boolean;
  telegramLinked: boolean;
  createdAt: string;
};

/** Phản hồi của đăng ký, đăng nhập, làm mới token */
export type AuthResponse = {
  accessToken: string;
  tokenType: "Bearer";
  expiresIn: number;
  user: User;
};
