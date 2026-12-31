package dev.motedeck.remote;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/** Resolves one selected descriptor from EventHub metadata. Never cache a node across reconnects. */
final class BluetoothNode {
    private static final Pattern DESCRIPTOR = Pattern.compile("[0-9a-fA-F]{40}");
    private static final Pattern PATH = Pattern.compile("/dev/input/event[0-9]+");
    private static final Pattern ENTRY = Pattern.compile("    -?[0-9]+: .*");
    private static final Pattern END = Pattern.compile("Input (?:Reader|Processor|Dispatcher) State(?: \\([^)]*\\))?:");
    private static final Pattern BLUETOOTH = Pattern.compile(
            "bus=0x0005, vendor=0x[0-9a-fA-F]{4}, product=0x[0-9a-fA-F]{4}, "
                    + "version=0x[0-9a-fA-F]{4}(?:, bluetoothAddress=[^,]+)?");

    private BluetoothNode() {}

    static String resolve(BufferedReader dump, String descriptor) throws IOException {
        if (descriptor == null || !DESCRIPTOR.matcher(descriptor).matches()) return null;
        boolean hub = false, devices = false, tail = false;
        Set<String> paths = new HashSet<>();
        Entry entry = null;
        String result = null;
        // Bound even a single unterminated line. A partial dump cannot prove uniqueness.
        StringBuilder buffer = new StringBuilder();
        for (int i = 0; i < 256 * 1024; i++) {
            int ch = dump.read();
            if (ch < 0 && !END.matcher(buffer).matches()) return null;
            if (ch >= 0 && ch != '\n') {
                if (buffer.length() >= 4096) return null;
                buffer.append((char) ch);
                continue;
            }
            int n = buffer.length();
            if (n > 0 && buffer.charAt(n - 1) == '\r') buffer.setLength(n - 1);
            String line = buffer.toString();
            buffer.setLength(0);
            if (line.isEmpty()) continue;
            if (line.equals("Event Hub State:")) {
                if (hub) return null;
                hub = true;
                continue;
            }
            boolean end = END.matcher(line).matches();
            if (!hub) {
                if (end) return null;
                continue;
            }
            if (line.equals("  Devices:")) {
                if (devices) return null;
                devices = true;
                continue;
            }
            if (!devices) {
                if (!line.startsWith("  ")) return null;
                continue;
            }

            boolean next = ENTRY.matcher(line).matches();
            boolean video = line.equals("  Unattached video devices:");
            if (next || video || end) {
                if (entry != null && descriptor.equalsIgnoreCase(entry.descriptor)) {
                    if (!descriptor.equals(entry.descriptor) || result != null || !entry.eligible()) return null;
                    result = entry.path;
                }
                if (end) return result;
                if (tail) return null;
                tail = video;
                entry = next ? new Entry(line) : null;
            } else if (!tail) {
                if (entry == null || !line.startsWith("      ")) return null;
                if (!entry.read(line.substring(6), paths)) return null;
            }
        }
        return null;
    }

    private static final class Entry {
        final boolean physical;
        String descriptor, path;
        Boolean bluetooth, keyboard, enabled;

        Entry(String header) {
            physical = header.charAt(4) >= '1' && header.charAt(4) <= '9'
                    && !header.endsWith("(aka device 0 - built-in keyboard)");
        }

        boolean eligible() {
            return physical && Boolean.TRUE.equals(bluetooth) && Boolean.TRUE.equals(keyboard)
                    && Boolean.TRUE.equals(enabled) && path != null && PATH.matcher(path).matches();
        }

        boolean read(String line, Set<String> paths) {
            int colon = line.indexOf(": ");
            if (colon < 0) return true;
            String field = line.substring(0, colon);
            switch (field) {
                case "Descriptor" -> {
                    if (descriptor != null) return false;
                    descriptor = line.substring(colon + 2);
                }
                case "Path" -> {
                    if (path != null) return false;
                    path = line.substring(colon + 2);
                    if (PATH.matcher(path).matches() && !paths.add(path)) return false;
                }
                case "Identifier" -> {
                    if (bluetooth != null) return false;
                    bluetooth = BLUETOOTH.matcher(line.substring(colon + 2)).matches();
                }
                case "Classes" -> {
                    if (keyboard != null) return false;
                    keyboard = externalKeyboard(line.substring(colon + 2));
                }
                case "Enabled" -> {
                    if (enabled != null) return false;
                    enabled = line.equals("Enabled: true");
                }
            }
            return true;
        }
    }

    private static boolean externalKeyboard(String classes) {
        // Older EventHub: KEYBOARD=bit 0, VIRTUAL=bit 30, EXTERNAL=bit 31.
        if (classes.matches("0[xX][0-9a-fA-F]{1,8}")) {
            long bits = Long.parseLong(classes.substring(2), 16);
            return (bits & 0xc0000001L) == 0x80000001L;
        }
        boolean keyboard = false, external = false;
        for (String item : classes.split("\\|", -1)) {
            String name = item.trim();
            if (name.equals("VIRTUAL") || !name.matches("[A-Z][A-Z0-9_]*")) return false;
            if (name.equals("KEYBOARD")) keyboard = true;
            if (name.equals("EXTERNAL")) external = true;
        }
        return keyboard && external;
    }
}
