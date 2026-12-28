package com.shiguang;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 无第三方依赖的 multipart/form-data 解析器（满足商品发布：文本字段 + 最多 6 张图片）。 */
public final class Multipart {
    private Multipart() {}

    public static final class FilePart {
        public final String field;
        public final String filename;
        public final String contentType;
        public final byte[] data;

        public FilePart(String field, String filename, String contentType, byte[] data) {
            this.field = field;
            this.filename = filename;
            this.contentType = contentType;
            this.data = data;
        }
    }

    public static final class Form {
        public final Map<String, String> fields = new LinkedHashMap<>();
        public final List<FilePart> files = new ArrayList<>();
        public String field(String name) { return fields.getOrDefault(name, ""); }
    }

    public static Form parse(Req req) {
        String ct = req.contentType();
        String lower = ct.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("multipart/form-data")) throw ApiException.badRequest("请求不是 multipart/form-data");
        String boundary = null;
        for (String seg : ct.split(";")) {
            String s = seg.trim();
            if (s.toLowerCase(Locale.ROOT).startsWith("boundary=")) {
                boundary = s.substring(9).trim();
                if (boundary.startsWith("\"") && boundary.endsWith("\"") && boundary.length() >= 2) {
                    boundary = boundary.substring(1, boundary.length() - 1);
                }
                break;
            }
        }
        if (boundary == null || boundary.isEmpty()) throw ApiException.badRequest("缺少 multipart boundary");

        byte[] body = req.body;
        byte[] delimiter = ("--" + boundary).getBytes(StandardCharsets.ISO_8859_1);
        int pos = indexOf(body, delimiter, 0);
        if (pos < 0) throw ApiException.badRequest("请求参数格式不正确");
        pos += delimiter.length;
        Form form = new Form();

        while (pos < body.length) {
            if (pos + 1 < body.length && body[pos] == '-' && body[pos + 1] == '-') break;
            if (pos + 1 < body.length && body[pos] == '\r' && body[pos + 1] == '\n') pos += 2;
            else if (pos < body.length && body[pos] == '\n') pos += 1;

            int headerEnd = indexOf(body, "\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1), pos);
            int sepLen = 4;
            if (headerEnd < 0) {
                headerEnd = indexOf(body, "\n\n".getBytes(StandardCharsets.ISO_8859_1), pos);
                sepLen = 2;
            }
            if (headerEnd < 0) break;
            String headers = new String(body, pos, headerEnd - pos, StandardCharsets.UTF_8);
            int dataStart = headerEnd + sepLen;
            int next = indexOf(body, delimiter, dataStart);
            if (next < 0) break;
            int dataEnd = next;
            if (dataEnd >= 2 && body[dataEnd - 2] == '\r' && body[dataEnd - 1] == '\n') dataEnd -= 2;
            else if (dataEnd >= 1 && body[dataEnd - 1] == '\n') dataEnd -= 1;

            String disposition = null;
            String contentType = "application/octet-stream";
            for (String line : headers.split("\r?\n")) {
                int colon = line.indexOf(':');
                if (colon < 0) continue;
                String k = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String v = line.substring(colon + 1).trim();
                if (k.equals("content-disposition")) disposition = v;
                else if (k.equals("content-type")) contentType = v;
            }
            if (disposition != null) {
                String name = extractParam(disposition, "name");
                String filename = extractParam(disposition, "filename");
                byte[] data = Arrays.copyOfRange(body, dataStart, Math.max(dataStart, dataEnd));
                if (filename != null) {
                    form.files.add(new FilePart(name == null ? "" : name, filename, contentType, data));
                } else if (name != null) {
                    form.fields.put(name, new String(data, StandardCharsets.UTF_8));
                }
            }
            pos = next + delimiter.length;
        }
        return form;
    }

    private static String extractParam(String disposition, String key) {
        for (String seg : disposition.split(";")) {
            String s = seg.trim();
            if (s.startsWith(key + "=")) {
                String v = s.substring(key.length() + 1).trim();
                if (v.startsWith("\"") && v.endsWith("\"") && v.length() >= 2) v = v.substring(1, v.length() - 1);
                return v;
            }
        }
        return null;
    }

    private static int indexOf(byte[] haystack, byte[] needle, int from) {
        if (needle.length == 0) return from;
        int limit = haystack.length - needle.length;
        outer:
        for (int i = Math.max(0, from); i <= limit; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }
}