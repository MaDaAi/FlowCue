package app.flowcue.platform;

public interface StartupManager {
    boolean isSupported();

    boolean isEnabled();

    /** @return true on success */
    boolean setEnabled(boolean enabled, boolean minimized);

    String unsupportedReason();

    StartupManager UNSUPPORTED = new StartupManager() {
        @Override
        public boolean isSupported() {
            return false;
        }

        @Override
        public boolean isEnabled() {
            return false;
        }

        @Override
        public boolean setEnabled(boolean enabled, boolean minimized) {
            return false;
        }

        @Override
        public String unsupportedReason() {
            return "Launch at startup is not supported on this platform yet";
        }
    };
}
