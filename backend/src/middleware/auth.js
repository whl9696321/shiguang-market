import jwt from 'jsonwebtoken';
import { JWT_SECRET } from '../config.js';

function readToken(req) {
  const h = req.headers.authorization || '';
  if (h.startsWith('Bearer ')) return h.slice(7).trim();
  return null;
}

/** 必须登录：校验通过后把 { id, username } 挂到 req.user */
export function authRequired(req, res, next) {
  const token = readToken(req);
  if (!token) return res.status(401).json({ message: '请先登录' });
  try {
    req.user = jwt.verify(token, JWT_SECRET);
    return next();
  } catch {
    return res.status(401).json({ message: '登录已过期，请重新登录' });
  }
}

/** 可选登录：带了合法 token 就解析，不带也放行 */
export function authOptional(req, res, next) {
  const token = readToken(req);
  if (token) {
    try {
      req.user = jwt.verify(token, JWT_SECRET);
    } catch {
      /* 忽略无效 token */
    }
  }
  return next();
}