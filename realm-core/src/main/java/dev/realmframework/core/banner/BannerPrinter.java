package dev.realmframework.core.banner;

import dev.realmframework.core.Banner;

import java.io.PrintStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Renders the startup proclamation.
 */
public final class BannerPrinter {

    private static final String RULE = "========================================";
    private static final String TITLE = "       THE REALM AWAKENS";
    private static final String FOOTER = "       LONG LIVE THE KING!";

    public record State(
            int subjects,
            int port,
            long seed,
            double dragonProbability,
            List<String> dragonTargets) {
    }

    private BannerPrinter() {
    }

    public static void print(State state, Banner mode, PrintStream out) {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(out, "out");
        if (mode == Banner.OFF) {
            return;
        }
        String text = render(state, mode);
        out.print(text);
        out.flush();
    }

    public static String render(State state, Banner mode) {
        if (mode == Banner.OFF) {
            return "";
        }
        String nl = System.lineSeparator();
        StringBuilder sb = new StringBuilder();
        boolean verbose = mode == Banner.VERBOSE;
        if (verbose) {
            sb.append(RULE).append(nl)
                    .append(TITLE).append(nl)
                    .append(RULE).append(nl)
                    .append(nl);
        }

        sb.append("[REALM] The King has entered the throne room.").append(nl);
        String subjectWord = state.subjects() == 1 ? "subject has" : "subjects have";
        sb.append("[REALM] ").append(state.subjects()).append(' ').append(subjectWord)
                .append(" been registered.").append(nl);
        if (state.subjects() > 0) {
            sb.append("[REALM] The Guilds have assembled.").append(nl);
        }
        sb.append("[REALM] The Royal Court is open on port ").append(state.port()).append('.').append(nl);
        sb.append("[REALM] The seed of fate is ").append(state.seed()).append('.').append(nl);

        if (!state.dragonTargets().isEmpty()) {
            sb.append(nl);
            sb.append("[CALAMITIES] A dragon has been spotted!").append(nl);
            for (String target : state.dragonTargets()) {
                sb.append("[CALAMITIES] ").append(target).append(" is under attack.").append(nl);
            }
            sb.append("[CALAMITIES] ").append(percent(state.dragonProbability()))
                    .append(" chance of dragon-related disruption.").append(nl);
        }

        if (verbose) {
            sb.append(nl)
                    .append(RULE).append(nl)
                    .append(FOOTER).append(nl)
                    .append(RULE).append(nl);
        }
        return sb.toString();
    }

    public static String percent(double probability) {
        return BigDecimal.valueOf(probability)
                .multiply(BigDecimal.valueOf(100))
                .stripTrailingZeros()
                .toPlainString() + "%";
    }
}
