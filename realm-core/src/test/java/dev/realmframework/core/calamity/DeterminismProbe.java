package dev.realmframework.core.calamity;

/**
 * Child-process entry point for the cross-JVM determinism test. Prints the decision sequence as a
 * string of '0'/'1' characters on a single line, and nothing else.
 *
 * <p>Arguments: {@code seed signature probability count}.
 */
public final class DeterminismProbe {

    private DeterminismProbe() {
    }

    public static void main(String[] args) {
        long seed = Long.parseLong(args[0]);
        String signature = args[1];
        double probability = Double.parseDouble(args[2]);
        int count = Integer.parseInt(args[3]);
        StringBuilder decisions = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            decisions.append(DragonAttack.fires(seed, signature, i, probability) ? '1' : '0');
        }
        System.out.println(decisions);
    }
}
