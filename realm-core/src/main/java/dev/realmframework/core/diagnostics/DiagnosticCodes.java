package dev.realmframework.core.diagnostics;

/**
 * Greppable diagnostic codes. Keep them stable; tests and users grep for them.
 */
public final class DiagnosticCodes {

    public static final String CFG_INVALID_KINGDOM = "REALM-CFG-001";
    public static final String CFG_INVALID_PROBABILITY = "REALM-CFG-002";
    public static final String CFG_INVALID_CONFIG = "REALM-CFG-003";
    public static final String CFG_MISSING_KEY = "REALM-CFG-004";
    public static final String CFG_INVALID_VALUE = "REALM-CFG-005";
    public static final String CFG_INVALID_CALAMITY_SETTING = "REALM-CFG-006";

    public static final String DI_MISSING_BEAN = "REALM-DI-001";
    public static final String DI_AMBIGUOUS_BEAN = "REALM-DI-002";
    public static final String DI_CIRCULAR_DEPENDENCY = "REALM-DI-003";
    public static final String DI_UNSUPPORTED_CONSTRUCTOR = "REALM-DI-004";
    public static final String DI_CONSTRUCTION_FAILED = "REALM-DI-005";
    public static final String DI_DUPLICATE_BEAN_NAME = "REALM-DI-006";
    public static final String DI_INVALID_LIFECYCLE_HOOK = "REALM-DI-007";
    public static final String DI_CORONATION_FAILED = "REALM-DI-008";
    public static final String DI_ABDICATION_FAILED = "REALM-DI-009";

    public static final String CAL_SEALED_GUILD = "REALM-CAL-001";
    public static final String CAL_PROXY_FAILED = "REALM-CAL-003";
    public static final String CAL_DRAGON_ATTACK = "REALM-CAL-002";
    public static final String CAL_PEASANT_REBELLION = "REALM-CAL-004";
    public static final String CAL_FAMINE = "REALM-CAL-005";
    public static final String CAL_BANDIT_RAID = "REALM-CAL-006";

    public static final String HTTP_BAD_REQUEST = "REALM-HTTP-001";
    public static final String HTTP_NOT_FOUND = "REALM-HTTP-002";
    public static final String HTTP_METHOD_NOT_ALLOWED = "REALM-HTTP-003";
    public static final String HTTP_INTERNAL_ERROR = "REALM-HTTP-004";
    public static final String HTTP_ROUTE_CONFIG = "REALM-HTTP-005";
    public static final String HTTP_BIND_FAILED = "REALM-HTTP-006";
    public static final String HTTP_PAYLOAD_TOO_LARGE = "REALM-HTTP-007";

    public static final String EVT_INVALID_LISTENER = "REALM-EVT-001";
    public static final String EVT_LISTENER_FAILED = "REALM-EVT-002";

    public static final String JOB_INVALID = "REALM-JOB-001";
    public static final String JOB_FAILED = "REALM-JOB-002";

    public static final String GUARD_INVALID = "REALM-GUARD-001";
    public static final String GUARD_VALIDATION_FAILED = "REALM-GUARD-002";
    public static final String GUARD_INVALID_CONSTRAINT = "REALM-GUARD-003";

    private DiagnosticCodes() {
    }
}
