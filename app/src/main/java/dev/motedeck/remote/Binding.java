package dev.motedeck.remote;

import java.net.URI;
import java.util.regex.Pattern;

/** On disk a binding without parameters is just its v1 enum name. */
final class Binding {
    static final Binding PASS = new Binding(Action.PASS,"");
    static final Pattern PACKAGE = Pattern.compile("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+");
    final Action action;
    final String arg;

    Binding(Action action) { this(action,""); }

    Binding(Action action,String arg) {
        this.action = action;
        this.arg = arg;
        boolean valid = switch (action) {
            case LAUNCH -> arg.length() < 256 && PACKAGE.matcher(arg).matches();
            case POINT -> arg.matches("[1-9][0-9]?,[1-9][0-9]?");
            case WEB -> validAddress(arg);
            default -> arg.isEmpty();
        };
        if (!valid) throw new IllegalArgumentException("无效的动作参数");
    }

    private boolean validAddress(String arg) {
        if (arg.length() > 2048) return false;
        try {
            URI uri = URI.create(arg);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                    && uri.getUserInfo() == null && uri.getPort() <= 65535;
        } catch (IllegalArgumentException invalid) { return false; }
    }

    String encode() { return arg.isEmpty() ? action.name() : action.name()+":"+arg; }

    static Binding parse(String raw) {
        int colon = raw.indexOf(':');
        if (colon < 0) return new Binding(Action.valueOf(raw));
        if (colon == raw.length()-1) throw new IllegalArgumentException("缺少动作参数");
        return new Binding(Action.valueOf(raw.substring(0,colon)),raw.substring(colon+1));
    }

    int percent(int index) { return Integer.parseInt(arg.split(",")[index]); }
}
