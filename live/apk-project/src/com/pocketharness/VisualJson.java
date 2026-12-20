package com.pocketharness.live;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Strict, bounded JSON reader and escaping helper for untrusted model replies.
 * Pure Java so the validator runs identically on a JVM and on Android.
 *
 * Rejects duplicate object keys, unescaped control characters, non-finite or
 * malformed numbers, trailing content, excessive nesting and excessive size.
 */
final class VisualJson {
    static final class Error extends Exception {
        Error(String message) { super(message); }
    }

    private static final int MAX_VALUES = 2048;

    private VisualJson() {}

    static Object parse(String raw, int maxBytes, int maxDepth) throws Error {
        if (raw == null) throw new Error("empty");
        if (raw.length() > maxBytes) throw new Error("size");
        byte[] utf8 = raw.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        if (utf8.length == 0) throw new Error("empty");
        if (utf8.length > maxBytes) throw new Error("size");
        Parser parser = new Parser(raw, maxDepth);
        parser.skipSpace();
        Object value = parser.value(1);
        parser.skipSpace();
        if (parser.at != raw.length()) throw new Error("trailing");
        return value;
    }

    private static final class Parser {
        final String s;
        final int maxDepth;
        int at;
        int values;

        Parser(String s, int maxDepth) {
            this.s = s;
            this.maxDepth = maxDepth;
        }

        void skipSpace() {
            while (at < s.length()) {
                char c = s.charAt(at);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') at++;
                else break;
            }
        }

        private Error bad(String why) { return new Error(why); }

        Object value(int depth) throws Error {
            if (++values > MAX_VALUES) throw bad("values");
            if (at >= s.length()) throw bad("unexpected_end");
            char c = s.charAt(at);
            if (c == '{') return object(depth);
            if (c == '[') return array(depth);
            if (c == '"') return string();
            if (c == 't') { literal("true"); return Boolean.TRUE; }
            if (c == 'f') { literal("false"); return Boolean.FALSE; }
            if (c == 'n') { literal("null"); return null; }
            if (c == '-' || (c >= '0' && c <= '9')) return number();
            throw bad("unexpected_char");
        }

        private void literal(String word) throws Error {
            if (!s.startsWith(word, at)) throw bad("literal");
            at += word.length();
        }

        private Map<String, Object> object(int depth) throws Error {
            if (depth > maxDepth) throw bad("depth");
            at++; // {
            Map<String, Object> map = new LinkedHashMap<>();
            skipSpace();
            if (at < s.length() && s.charAt(at) == '}') { at++; return map; }
            while (true) {
                skipSpace();
                if (at >= s.length() || s.charAt(at) != '"') throw bad("key");
                String key = string();
                if (map.containsKey(key)) throw bad("duplicate_key");
                skipSpace();
                if (at >= s.length() || s.charAt(at) != ':') throw bad("colon");
                at++;
                skipSpace();
                Object value = value(depth + 1);
                map.put(key, value);
                skipSpace();
                if (at >= s.length()) throw bad("unterminated_object");
                char c = s.charAt(at++);
                if (c == '}') return map;
                if (c != ',') throw bad("object_separator");
            }
        }

        private List<Object> array(int depth) throws Error {
            if (depth > maxDepth) throw bad("depth");
            at++; // [
            List<Object> list = new ArrayList<>();
            skipSpace();
            if (at < s.length() && s.charAt(at) == ']') { at++; return list; }
            while (true) {
                skipSpace();
                list.add(value(depth + 1));
                skipSpace();
                if (at >= s.length()) throw bad("unterminated_array");
                char c = s.charAt(at++);
                if (c == ']') return list;
                if (c != ',') throw bad("array_separator");
            }
        }

        private String string() throws Error {
            at++; // "
            StringBuilder out = new StringBuilder();
            while (at < s.length()) {
                char c = s.charAt(at++);
                if (c == '"') return out.toString();
                if (c < 0x20 || c == 0x7f) throw bad("control");
                if (c != '\\') { out.append(c); continue; }
                if (at >= s.length()) throw bad("escape");
                char e = s.charAt(at++);
                switch (e) {
                    case '"': out.append('"'); break;
                    case '\\': out.append('\\'); break;
                    case '/': out.append('/'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'u':
                        if (at + 4 > s.length()) throw bad("unicode");
                        int code = 0;
                        for (int i = 0; i < 4; i++) {
                            int d = Character.digit(s.charAt(at + i), 16);
                            if (d < 0) throw bad("unicode");
                            code = (code << 4) | d;
                        }
                        at += 4;
                        out.append((char) code);
                        break;
                    default: throw bad("escape");
                }
            }
            throw bad("unterminated_string");
        }

        private BigDecimal number() throws Error {
            int start = at;
            if (s.charAt(at) == '-') at++;
            if (at >= s.length()) throw bad("number");
            char c = s.charAt(at);
            if (c == '0') {
                at++;
                if (at < s.length() && Character.isDigit(s.charAt(at))) throw bad("number");
            } else if (c >= '1' && c <= '9') {
                while (at < s.length() && Character.isDigit(s.charAt(at))) at++;
            } else throw bad("number");
            if (at < s.length() && s.charAt(at) == '.') {
                at++;
                int digits = at;
                while (at < s.length() && Character.isDigit(s.charAt(at))) at++;
                if (at == digits) throw bad("number");
            }
            if (at < s.length() && (s.charAt(at) == 'e' || s.charAt(at) == 'E')) {
                at++;
                if (at < s.length() && (s.charAt(at) == '+' || s.charAt(at) == '-')) at++;
                int digits = at;
                while (at < s.length() && Character.isDigit(s.charAt(at))) at++;
                if (at == digits) throw bad("number");
            }
            String text = s.substring(start, at);
            if (text.length() > 64) throw bad("number");
            try {
                return new BigDecimal(text);
            } catch (NumberFormatException failure) {
                throw bad("number");
            }
        }
    }

    static String quote(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20 || c == 0x7f || c == '\u2028' || c == '\u2029') {
                        out.append(String.format("\\u%04x", (int) c));
                    } else out.append(c);
            }
        }
        return out.append('"').toString();
    }

    static String write(Object value) {
        if (value == null) return "null";
        if (value instanceof String) return quote((String) value);
        if (value instanceof Boolean || value instanceof Number) return String.valueOf(value);
        if (value instanceof Map) {
            StringBuilder out = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) value).entrySet()) {
                if (!first) out.append(',');
                first = false;
                out.append(quote(String.valueOf(e.getKey()))).append(':').append(write(e.getValue()));
            }
            return out.append('}').toString();
        }
        if (value instanceof Iterable) {
            StringBuilder out = new StringBuilder("[");
            boolean first = true;
            for (Object item : (Iterable<?>) value) {
                if (!first) out.append(',');
                first = false;
                out.append(write(item));
            }
            return out.append(']').toString();
        }
        throw new IllegalArgumentException("value");
    }
}
