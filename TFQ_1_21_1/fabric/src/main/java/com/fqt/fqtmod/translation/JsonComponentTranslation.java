package com.fqt.fqtmod.translation;

import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A translation plan for a Minecraft JSON text component. Only quoted visible
 * literals are replaced, so every other source byte (including custom click
 * payloads, styles, identifiers and JSON whitespace) survives unchanged.
 */
public final class JsonComponentTranslation {
    private final String original;
    private final List<Literal> literals;
    private final List<String> texts;

    private JsonComponentTranslation(String original, List<Node> nodes, String language) {
        this.original = original;
        List<Literal> prepared = new ArrayList<>();
        List<String> payloads = new ArrayList<>();
        for (Node node : nodes) {
            TextFormatUtils.TranslatableText text = TextFormatUtils.prepareLiteralForTranslation(node.text, language);
            List<String> parts = text.getTextsForTranslation();
            if (!parts.isEmpty()) {
                prepared.add(new Literal(node, text, parts.size()));
                payloads.addAll(parts);
            }
        }
        literals = List.copyOf(prepared);
        texts = List.copyOf(payloads);
    }

    static JsonComponentTranslation prepare(String original, String language) {
        List<Node> nodes = visibleLiterals(original);
        return nodes == null ? null : new JsonComponentTranslation(original, nodes, language);
    }

    static boolean hasRenderableText(String original) {
        List<Node> nodes = visibleLiterals(original);
        return nodes != null && !nodes.isEmpty();
    }

    static String resolveTranslationKeys(String original) {
        List<Node> nodes = componentLiterals(original);
        if (nodes == null || nodes.isEmpty()) return original;
        StringBuilder result = new StringBuilder(original.length());
        int position = 0;
        for (Node node : nodes) {
            String resolved = TextFormatUtils.resolveLiteralTranslationKeys(node.text);
            result.append(original, position, node.start);
            result.append(resolved.equals(node.text) ? original.substring(node.start, node.end)
                    : new JsonPrimitive(resolved).toString());
            position = node.end;
        }
        return result.append(original, position, original.length()).toString();
    }

    List<String> getTextsForTranslation() {
        return texts;
    }

    String reconstruct(List<String> translated) {
        // A shortened provider response must not shift text into a different leaf.
        if (translated.size() != texts.size() || translated.stream().anyMatch(s -> s == null)) return original;
        StringBuilder result = new StringBuilder(original.length());
        int sourcePosition = 0;
        int translationPosition = 0;
        for (Literal literal : literals) {
            Node node = literal.node;
            String value = literal.text.reconstruct(translated.subList(translationPosition,
                    translationPosition + literal.count));
            translationPosition += literal.count;
            // Component array strings concatenate directly: spaces at their edges matter.
            value = preserveBoundaryWhitespace(node.text, value);
            result.append(original, sourcePosition, node.start);
            result.append(value.equals(node.text) ? original.substring(node.start, node.end)
                    : new JsonPrimitive(value).toString());
            sourcePosition = node.end;
        }
        return result.append(original, sourcePosition, original.length()).toString();
    }

    private static String preserveBoundaryWhitespace(String source, String translated) {
        if (translated == null || translated.isBlank()) return source;
        int start = 0;
        int end = source.length();
        while (start < end && Character.isWhitespace(source.charAt(start))) start++;
        while (end > start && Character.isWhitespace(source.charAt(end - 1))) end--;
        return source.substring(0, start) + translated.strip() + source.substring(end);
    }

    private static List<Node> visibleLiterals(String original) {
        List<Node> nodes = componentLiterals(original);
        return nodes == null ? null : nodes.stream().filter(n -> isTranslatableLiteral(n.text)).toList();
    }

    private static List<Node> componentLiterals(String original) {
        if (original == null) return null;
        String trimmed = original.trim();
        if (!((trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]")))) return null;
        try {
            // Gson validates all values before the source-span reader visits them.
            JsonParser.parseString(original);
            Reader reader = new Reader(original);
            Node root = reader.readValue(0);
            reader.whitespace();
            if (reader.position != original.length() || !isComponent(root)) return List.of();
            List<Node> visible = new ArrayList<>();
            collectComponent(root, visible);
            // Hover and extra fields may occur in any order in the source.
            visible.sort(java.util.Comparator.comparingInt(n -> n.start));
            return visible;
        } catch (RuntimeException ignored) {
            // Leave malformed or unsupported technical JSON completely intact.
            return null;
        }
    }

    private static boolean isComponent(Node node) {
        if (node == null) return false;
        if (node.text != null) return true;
        if (node.items != null) return !node.items.isEmpty() && node.items.stream().allMatch(JsonComponentTranslation::isComponent);
        if (node.fields == null) return false;
        Map<String, Node> object = node.fields;
        return isString(object.get("text")) || isString(object.get("translate"))
                || isString(object.get("keybind")) || isString(object.get("selector"))
                || isString(object.get("nbt")) || isScore(object.get("score"));
    }

    private static boolean isScore(Node node) {
        return node != null && node.fields != null && isString(node.fields.get("name"))
                && isString(node.fields.get("objective"));
    }

    private static boolean isString(Node node) {
        return node != null && node.text != null;
    }

    private static void collectComponent(Node node, List<Node> visible) {
        if (!isComponent(node)) return;
        if (node.text != null) {
            visible.add(node);
        } else if (node.items != null) {
            for (Node item : node.items) collectComponent(item, visible);
        } else {
            Map<String, Node> fields = node.fields;
            addLiteral(fields.get("text"), visible);
            if (isString(fields.get("translate"))) addLiteral(fields.get("fallback"), visible);
            collectChildren(fields.get("extra"), visible);
            collectChildren(fields.get("with"), visible);
            collectComponent(fields.get("separator"), visible);
            collectHover(fields.get("hover_event"), visible);
            collectHover(fields.get("hoverEvent"), visible);
        }
    }

    private static void collectChildren(Node node, List<Node> visible) {
        if (node != null && node.items != null) {
            for (Node item : node.items) collectComponent(item, visible);
        }
    }

    private static void collectHover(Node node, List<Node> visible) {
        if (node == null || node.fields == null) return;
        Node action = node.fields.get("action");
        if (!isString(action) || !"show_text".equals(action.text)) return;
        collectComponent(node.fields.get("value"), visible);
        collectComponent(node.fields.get("contents"), visible);
    }

    private static void addLiteral(Node node, List<Node> visible) {
        if (isString(node)) visible.add(node);
    }

    private static boolean isTranslatableLiteral(String text) {
        String trimmed = text.trim();
        if (trimmed.isEmpty() || trimmed.codePoints().noneMatch(Character::isLetter)) return false;
        // Even in a visible string position, a stand-alone technical token is opaque.
        return !trimmed.matches("(?i)(?:https?|ftp|file)://\\S+|www\\.\\S+")
                && !trimmed.startsWith("/")
                && !trimmed.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
                && !trimmed.matches("key\\.[A-Za-z0-9_.-]+")
                && !TextFormatUtils.shouldSkipLiteralLine(trimmed);
    }

    private record Literal(Node node, TextFormatUtils.TranslatableText text, int count) {}

    private static final class Node {
        final int start;
        final int end;
        final String text;
        final Map<String, Node> fields;
        final List<Node> items;

        Node(int start, int end, String text, Map<String, Node> fields, List<Node> items) {
            this.start = start;
            this.end = end;
            this.text = text;
            this.fields = fields;
            this.items = items;
        }
    }

    /** A small strict JSON reader retaining the exact extent of every string literal. */
    private static final class Reader {
        final String source;
        int position;

        Reader(String source) {
            this.source = source;
        }

        void whitespace() {
            while (position < source.length() && Character.isWhitespace(source.charAt(position))) position++;
        }

        Node readValue(int depth) {
            if (depth > 128) throw new IllegalArgumentException("Component is too deeply nested");
            whitespace();
            int start = position;
            char token = source.charAt(position);
            if (token == '"') {
                position++;
                while (position < source.length()) {
                    char c = source.charAt(position++);
                    if (c == '\\') position++;
                    else if (c == '"') return new Node(start, position,
                            JsonParser.parseString(source.substring(start, position)).getAsString(), null, null);
                }
                throw new IllegalArgumentException("Unterminated JSON string");
            }
            if (token == '{') {
                position++;
                Map<String, Node> fields = new LinkedHashMap<>();
                whitespace();
                if (take('}')) return new Node(start, position, null, fields, null);
                do {
                    Node key = readValue(depth + 1);
                    if (key.text == null || !take(':')) throw new IllegalArgumentException("Invalid JSON key");
                    if (fields.put(key.text, readValue(depth + 1)) != null) {
                        throw new IllegalArgumentException("Duplicate JSON key");
                    }
                    whitespace();
                    if (take('}')) return new Node(start, position, null, fields, null);
                } while (take(','));
                throw new IllegalArgumentException("Invalid JSON object");
            }
            if (token == '[') {
                position++;
                List<Node> items = new ArrayList<>();
                whitespace();
                if (take(']')) return new Node(start, position, null, null, items);
                do {
                    items.add(readValue(depth + 1));
                    whitespace();
                    if (take(']')) return new Node(start, position, null, null, items);
                } while (take(','));
                throw new IllegalArgumentException("Invalid JSON array");
            }
            while (position < source.length() && ",]} \t\r\n".indexOf(source.charAt(position)) < 0) position++;
            String primitive = source.substring(start, position);
            if (primitive.isEmpty() || !(primitive.equals("true") || primitive.equals("false") || primitive.equals("null")
                    || primitive.matches("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]+)?"))) {
                throw new IllegalArgumentException("Invalid JSON primitive");
            }
            return new Node(start, position, null, null, null);
        }

        boolean take(char expected) {
            whitespace();
            if (position < source.length() && source.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }
    }
}
