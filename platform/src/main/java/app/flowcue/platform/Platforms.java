package app.flowcue.platform;

import app.flowcue.platform.windows.WindowsPlatform;

public final class Platforms {
    private Platforms() {
    }

    public static Platform current() {
        if (System.getProperty("os.name", "").toLowerCase().startsWith("windows")) {
            try {
                return new WindowsPlatform();
            } catch (Throwable t) {
                // JNA unavailable: degrade instead of failing to start
                return new GenericPlatform();
            }
        }
        return new GenericPlatform();
    }
}
