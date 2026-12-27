import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

/* 目录定位：backend/ 与项目根目录 */
export const BACKEND_ROOT = path.resolve(__dirname, '..');
export const PROJECT_ROOT = path.resolve(BACKEND_ROOT, '..');

/**
 * 数据库文件：默认 backend/data/market.db，可用环境变量 SG_DB_FILE 覆盖
 * （测试时复制一份临时库，避免污染主库）
 */
export const DB_FILE = process.env.SG_DB_FILE
  ? path.resolve(process.env.SG_DB_FILE)
  : path.join(BACKEND_ROOT, 'data', 'market.db');

/** 用户上传图片目录：默认 backend/uploads，可用 SG_UPLOAD_DIR 覆盖 */
export const UPLOAD_DIR = process.env.SG_UPLOAD_DIR
  ? path.resolve(process.env.SG_UPLOAD_DIR)
  : path.join(BACKEND_ROOT, 'uploads');

/** 监听端口：默认 3000，可用 PORT 覆盖（禁止占用 3000/8001/8002/4173）；非法端口回退默认值 */
const parsedPort = Number(process.env.PORT || 3000);
export const PORT =
  Number.isFinite(parsedPort) && parsedPort > 0 && parsedPort <= 65535 ? parsedPort : 3000;

/**
 * JWT 签名密钥：生产环境必须通过 JWT_SECRET 环境变量注入；
 * 仓库内只保留开发用的兜底默认值，不写真实密钥。
 */
export const JWT_SECRET = process.env.JWT_SECRET || 'shiguang-market-dev-secret-2026';

/** 三个辅助服务地址（Python 推荐 / Java 统计） */
export const PY_URL = process.env.PY_URL || 'http://127.0.0.1:8001';
export const JAVA_URL = process.env.JAVA_URL || 'http://127.0.0.1:8002';

/** x86-64 汇编校验程序路径 */
export const ASM_EXE = process.env.ASM_EXE || path.join(PROJECT_ROOT, 'asm', 'verify.exe');
