import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class JsonParser {
    private final String text;
    private int index;

    private JsonParser(String text) {
        this.text = text;
    }

    public static Object parse(String text) {
        JsonParser parser = new JsonParser(text);
        Object value = parser.readValue();
        parser.skipWhitespace();
        if (parser.index != text.length()) {
            throw new IllegalArgumentException("Unexpected content after JSON value.");
        }
        return value;
    }

    private Object readValue() {
        skipWhitespace();
        if (index >= text.length()) {
            throw new IllegalArgumentException("Unexpected end of JSON.");
        }
        char current = text.charAt(index);
        if (current == '{') {
            return readObject();
        }
        if (current == '[') {
            return readArray();
        }
        if (current == '"') {
            return readString();
        }
        if (current == 't' || current == 'f') {
            return readBoolean();
        }
        if (current == 'n') {
            readLiteral("null");
            return null;
        }
        return readNumber();
    }

    private Map<String, Object> readObject() {
        Map<String, Object> object = new LinkedHashMap<>();
        index++;
        skipWhitespace();
        if (take('}')) {
            return object;
        }
        while (true) {
            skipWhitespace();
            if (index >= text.length() || text.charAt(index) != '"') {
                throw new IllegalArgumentException("Expected a JSON object key.");
            }
            String key = readString();
            skipWhitespace();
            require(':');
            object.put(key, readValue());
            skipWhitespace();
            if (take('}')) {
                return object;
            }
            require(',');
        }
    }

    private List<Object> readArray() {
        List<Object> array = new ArrayList<>();
        index++;
        skipWhitespace();
        if (take(']')) {
            return array;
        }
        while (true) {
            array.add(readValue());
            skipWhitespace();
            if (take(']')) {
                return array;
            }
            require(',');
        }
    }

    private String readString() {
        require('"');
        StringBuilder value = new StringBuilder();
        while (index < text.length()) {
            char current = text.charAt(index++);
            if (current == '"') {
                return value.toString();
            }
            if (current != '\\') {
                value.append(current);
                continue;
            }
            if (index >= text.length()) {
                throw new IllegalArgumentException("Unfinished JSON escape.");
            }
            char escape = text.charAt(index++);
            if (escape == '"' || escape == '\\' || escape == '/') {
                value.append(escape);
            } else if (escape == 'b') {
                value.append('\b');
            } else if (escape == 'f') {
                value.append('\f');
            } else if (escape == 'n') {
                value.append('\n');
            } else if (escape == 'r') {
                value.append('\r');
            } else if (escape == 't') {
                value.append('\t');
            } else if (escape == 'u') {
                if (index + 4 > text.length()) {
                    throw new IllegalArgumentException("Invalid Unicode escape.");
                }
                value.append((char) Integer.parseInt(text.substring(index, index + 4), 16));
                index += 4;
            } else {
                throw new IllegalArgumentException("Invalid JSON escape.");
            }
        }
        throw new IllegalArgumentException("Unterminated JSON string.");
    }

    private Double readNumber() {
        int start = index;
        if (take('-')) {
            // Sign consumed.
        }
        while (index < text.length() && Character.isDigit(text.charAt(index))) {
            index++;
        }
        if (take('.')) {
            while (index < text.length() && Character.isDigit(text.charAt(index))) {
                index++;
            }
        }
        if (index < text.length() && (text.charAt(index) == 'e' || text.charAt(index) == 'E')) {
            index++;
            if (index < text.length() && (text.charAt(index) == '+' || text.charAt(index) == '-')) {
                index++;
            }
            while (index < text.length() && Character.isDigit(text.charAt(index))) {
                index++;
            }
        }
        if (start == index) {
            throw new IllegalArgumentException("Invalid JSON number.");
        }
        return Double.valueOf(text.substring(start, index));
    }

    private Boolean readBoolean() {
        if (text.startsWith("true", index)) {
            readLiteral("true");
            return true;
        }
        readLiteral("false");
        return false;
    }

    private void readLiteral(String literal) {
        if (!text.startsWith(literal, index)) {
            throw new IllegalArgumentException("Invalid JSON literal.");
        }
        index += literal.length();
    }

    private void skipWhitespace() {
        while (index < text.length() && Character.isWhitespace(text.charAt(index))) {
            index++;
        }
    }

    private boolean take(char expected) {
        if (index < text.length() && text.charAt(index) == expected) {
            index++;
            return true;
        }
        return false;
    }

    private void require(char expected) {
        if (!take(expected)) {
            throw new IllegalArgumentException("Expected '" + expected + "' in JSON.");
        }
    }
}
