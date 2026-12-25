import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

export const BACKEND_ROOT = path.resolve(__dirname, '..');
export const PROJECT_ROOT = path.resolve(BACKEND_ROOT, '..');
export const UPLOAD_DIR = path.join(BACKEND_ROOT, 'uploads');
export const DB_FILE = path.join(BACKEND_ROOT, 'data', 'market.db');

export const PORT = Number(process.env.PORT || 3000);
export const JWT_SECRET = process.env.JWT_SECRET || 'shiguang-market-dev-secret-2026';
export const PY_URL = process.env.PY_URL || 'http://127.0.0.1:8001';
export const JAVA_URL = process.env.JAVA_URL || 'http://127.0.0.1:8002';
export const ASM_EXE = process.env.ASM_EXE || path.join(PROJECT_ROOT, 'asm', 'verify.exe');