package com.fongmi.android.tv.ui.custom;

/**
 * Context-aware skip intro / outro policy for fullscreen Long-Down remote shortcut.
 * Pure Java so JVM tests verify every time window without Android runtime coupling.
 */
public final class CinemaSkipShortcut {

    public static final long INTRO_WINDOW_MS = 5 * 60_000L;
    public static final long OUTRO_WINDOW_MS = 5 * 60_000L;
    public static final long MIN_MARK_MS = 3_000L;
    public static final long GRACE_MS = 5_000L;
    public static final long SKIP_DELTA_MS = 2_000L;

    public enum Action {
        SKIP_INTRO,
        MARK_INTRO,
        SKIP_OUTRO_NEXT,
        MARK_OUTRO,
        OPEN_SKIP_SETTINGS
    }

    public static final class Decision {
        public final Action action;
        public final long targetMs;

        public Decision(Action action, long targetMs) {
            this.action = action;
            this.targetMs = targetMs;
        }
    }

    private CinemaSkipShortcut() {
    }

    public static Decision decide(long positionMs, long durationMs, long openingMs, long endingMs) {
        if (durationMs <= 0L || positionMs < 0L) {
            return new Decision(Action.OPEN_SKIP_SETTINGS, 0L);
        }
        long clampedPos = Math.min(positionMs, durationMs);
        long safeOpening = Math.max(0L, openingMs);
        long safeEnding = Math.max(0L, endingMs);

        long introLimit = Math.min(durationMs / 2L, Math.max(INTRO_WINDOW_MS, safeOpening + GRACE_MS));
        if (clampedPos < introLimit) {
            if (safeOpening > clampedPos + SKIP_DELTA_MS && safeOpening < durationMs) {
                return new Decision(Action.SKIP_INTRO, safeOpening);
            }
            if (clampedPos >= MIN_MARK_MS) {
                return new Decision(Action.MARK_INTRO, clampedPos);
            }
            return new Decision(Action.OPEN_SKIP_SETTINGS, 0L);
        }

        long remaining = durationMs - clampedPos;
        long outroLimit = Math.min(durationMs / 2L, Math.max(OUTRO_WINDOW_MS, safeEnding + GRACE_MS));
        if (remaining <= outroLimit) {
            if (safeEnding > 0L) {
                return new Decision(Action.SKIP_OUTRO_NEXT, safeEnding);
            }
            if (remaining >= MIN_MARK_MS) {
                return new Decision(Action.MARK_OUTRO, remaining);
            }
            return new Decision(Action.OPEN_SKIP_SETTINGS, 0L);
        }

        return new Decision(Action.OPEN_SKIP_SETTINGS, 0L);
    }
}
