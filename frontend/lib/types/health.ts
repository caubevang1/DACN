/** Phản hồi của GET /api/health */
export type Health = {
  status: "UP" | "DOWN";
  profiles: string[];
  db: {
    status: "UP" | "DOWN";
    user?: string;
    venues?: number;
  };
};
