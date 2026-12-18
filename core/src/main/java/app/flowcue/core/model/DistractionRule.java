package app.flowcue.core.model;

/**
 * @param profileId null = applies to all profiles
 * @param allow     true = allowlist entry that overrides block rules
 */
public record DistractionRule(long id, RuleKind kind, String pattern, String label, boolean allow,
                              boolean enabled, Long profileId) {
    public DistractionRule {
        if (kind == null) {
            throw new IllegalArgumentException("Rule kind required");
        }
        pattern = Validation.requireName(pattern, "Pattern", 200).toLowerCase(java.util.Locale.ROOT);
        label = Validation.optionalText(label, 80);
    }

    public String displayName() {
        return label != null ? label : pattern;
    }
}
