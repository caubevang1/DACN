import { cpSync, mkdirSync } from "node:fs";
import { join } from "node:path";

// Separate dev lock, cache and generated TypeScript files from the running application.
const dir = process.argv[2];
mkdirSync(dir, { recursive: true });
for (const file of ["app", "components", "hooks", "lib", "public", "package.json", "next.config.ts", "tsconfig.json"]) {
  cpSync(file, join(dir, file), { recursive: true });
}
