package dev.realmframework.core.calamity;

/**
 * Turns technical names into medieval display names ("TreasuryGuild" -> "Treasury Guild").
 */
public final class DisplayNames {

    private DisplayNames() {
    }

    public static String of(Class<?> type) {
        return splitCamelCase(type.getSimpleName());
    }

    static String splitCamelCase(String name) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (i > 0 && Character.isUpperCase(c) && (Character.isLowerCase(name.charAt(i - 1))
                    || (i + 1 < name.length() && Character.isLowerCase(name.charAt(i + 1))))) {
                sb.append(' ');
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
