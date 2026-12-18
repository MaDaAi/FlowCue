package app.flowcue.platform;

import java.util.Map;

public interface GlobalHotkeys {
    /**
     * Registers the bindings (action id -> "Ctrl+Alt+F"), replacing previous ones.
     *
     * @return action ids that could not be registered (conflict with another app, or invalid)
     */
    Map<String, String> register(Map<String, String> bindings, java.util.function.Consumer<String> onAction);

    void unregisterAll();

    boolean isSupported();

    GlobalHotkeys UNSUPPORTED = new GlobalHotkeys() {
        @Override
        public Map<String, String> register(Map<String, String> b, java.util.function.Consumer<String> a) {
            java.util.Map<String, String> all = new java.util.LinkedHashMap<>();
            b.keySet().forEach(k -> all.put(k, "Global shortcuts are not supported on this platform yet"));
            return all;
        }

        @Override
        public void unregisterAll() {
        }

        @Override
        public boolean isSupported() {
            return false;
        }
    };
}
