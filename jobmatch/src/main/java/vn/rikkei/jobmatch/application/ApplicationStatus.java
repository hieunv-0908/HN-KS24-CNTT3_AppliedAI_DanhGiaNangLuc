package vn.rikkei.jobmatch.application;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/** Trạng thái hợp lệ của hồ sơ ứng tuyển và ma trận chuyển trạng thái. */
public enum ApplicationStatus {
    SUBMITTED,
    REVIEWING,
    REJECTED,
    HIRED;

    private static final Map<ApplicationStatus, Set<ApplicationStatus>> ALLOWED_TRANSITIONS =
            new EnumMap<>(ApplicationStatus.class);

    static {
        ALLOWED_TRANSITIONS.put(SUBMITTED, EnumSet.of(REVIEWING, REJECTED));
        ALLOWED_TRANSITIONS.put(REVIEWING, EnumSet.of(REJECTED, HIRED));
        ALLOWED_TRANSITIONS.put(REJECTED, EnumSet.noneOf(ApplicationStatus.class));
        ALLOWED_TRANSITIONS.put(HIRED, EnumSet.noneOf(ApplicationStatus.class));
    }

    public boolean canTransitionTo(ApplicationStatus target) {
        return ALLOWED_TRANSITIONS.getOrDefault(this, EnumSet.noneOf(ApplicationStatus.class)).contains(target);
    }

    public static ApplicationStatus parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return ApplicationStatus.valueOf(raw.trim().toUpperCase());
    }
}
