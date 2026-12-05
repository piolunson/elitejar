package dev.elitejar.core;

import java.util.List;
import java.util.regex.Pattern;

final class GlobMatcher {

    private GlobMatcher() {
    }

    static boolean matchesAny(List<String> globs, String internalName) {
        if (globs == null || globs.isEmpty()) {
            return false;
        }
        String dotted = ClassNames.dotted(internalName);
        for (String glob : globs) {
            if (glob == null) {
                continue;
            }
            String pattern = glob.trim();
            if (pattern.isEmpty()) {
                continue;
            }
            Pattern regex = Pattern.compile(toRegex(pattern));
            if (regex.matcher(internalName).matches() || regex.matcher(dotted).matches()) {
                return true;
            }
        }
        return false;
    }

    private static String toRegex(String glob) {
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            switch (c) {
                case '*':
                    regex.append(".*");
                    break;
                case '?':
                    regex.append('.');
                    break;
                default:
                    if ("\\.[]{}()<>+-=!|^$".indexOf(c) >= 0) {
                        regex.append('\\');
                    }
                    regex.append(c);
                    break;
            }
        }
        return regex.toString();
    }
}
