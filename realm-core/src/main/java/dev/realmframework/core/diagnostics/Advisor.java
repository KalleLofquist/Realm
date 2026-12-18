package dev.realmframework.core.diagnostics;

/**
 * Renders a {@link RealmDiagnostic}. Codes and technical causes come first; the flourish is a
 * renderer on top.
 */
public final class Advisor {

    private final AdvisorStyle style;

    public Advisor() {
        this(AdvisorStyle.WISE);
    }

    public Advisor(AdvisorStyle style) {
        this.style = style == null ? AdvisorStyle.WISE : style;
    }

    public String render(RealmDiagnostic diagnostic) {
        if (style == AdvisorStyle.PLAIN) {
            return "[" + diagnostic.code() + "] [" + diagnostic.severity() + "] "
                    + diagnostic.technical()
                    + " Remedy: " + diagnostic.remedy();
        }
        StringBuilder sb = new StringBuilder();
        sb.append('[').append(diagnostic.code()).append("] [").append(diagnostic.severity()).append("] ")
                .append("The Royal Advisor speaks: \"").append(diagnostic.medieval()).append('"')
                .append(System.lineSeparator());
        sb.append("    Cause: ").append(diagnostic.technical()).append(System.lineSeparator());
        sb.append("    Remedy: ").append(diagnostic.remedy());
        return sb.toString();
    }
}
