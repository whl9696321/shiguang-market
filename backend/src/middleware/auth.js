import jwt from 'jsonwebtoken';
import { JWT_SECRET } from '../config.js';

const TOKEN_INVALID = '登录已过期，请重新登录';

function readToken(req) {
  const h = req.headers.authorization || '';
  if (h.startsWith('Bearer ')) return h.slice(7).trim();
  return null;
}

/**
 * 校验 JWT：签名有效且 payload 含合法的正数 id 才算通过。
 * 通过返回 { id, username }，否则返回 null。
 */
function verifyToken(token) {
  try {
    const payload = jwt.verify(token, JWT_SECRET);
    const id = Number(payload?.id);
    if (!Number.isInteger(id) || id <= 0) return null;
    return { id, username: payload.username };
  } catch {
    return null;
  }
}

/** 必须登录：校验通过后把 { id, username } 挂到 req.user；失败统一 401 */
export function authRequired(req, res, next) {
  const token = readToken(req);
  if (!token) return res.status(401).json({ message: '请先登录' });
  const parsed = verifyToken(token);
  if (!parsed) return res.status(401).json({ message: TOKEN_INVALID });
  req.user = parsed;
  return next();
}

/** 可选登录：带了合法 token 就解析，不带或无效都放行 */
export function authOptional(req, res, next) {
  const token = readToken(req);
  if (token) {
    const parsed = verifyToken(token);
    if (parsed) req.user = parsed;
  }
  return next();
}
