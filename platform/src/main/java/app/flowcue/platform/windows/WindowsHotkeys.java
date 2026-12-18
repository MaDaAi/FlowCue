package app.flowcue.platform.windows;

import app.flowcue.platform.GlobalHotkeys;
import app.flowcue.platform.HotkeyParser;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef;
import com.sun.jna.platform.win32.WinUser;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * System-wide shortcuts via {@code RegisterHotKey}. Windows itself rejects a combination that
 * another application already owns, which is how conflicts are detected. Hotkeys are registered
 * and dispatched on one dedicated message-loop thread, as the API requires.
 */
final class WindowsHotkeys implements GlobalHotkeys {
    private static final Logger LOG = Logger.getLogger(WindowsHotkeys.class.getName());
    private static final int MOD_ALT = 0x1, MOD_CONTROL = 0x2, MOD_SHIFT = 0x4, MOD_WIN = 0x8, MOD_NOREPEAT = 0x4000;
    private static final int WM_HOTKEY = 0x0312, WM_QUIT = 0x0012;

    private Thread thread;
    private volatile int threadId;

    @Override
    public boolean isSupported() {
        return true;
    }

    @Override
    public synchronized Map<String, String> register(Map<String, String> bindings, Consumer<String> onAction) {
        unregisterAll();
        Map<String, String> failures = new LinkedHashMap<>();
        Map<Integer, String> idToAction = new HashMap<>();
        Map<Integer, HotkeyParser.Hotkey> toRegister = new LinkedHashMap<>();
        int id = 1;
        for (Map.Entry<String, String> e : bindings.entrySet()) {
            if (e.getValue() == null || e.getValue().isBlank()) {
                continue;
            }
            Optional<HotkeyParser.Hotkey> hk = HotkeyParser.parse(e.getValue());
            if (hk.isEmpty()) {
                failures.put(e.getKey(), "\"" + e.getValue() + "\" isn't a usable shortcut (needs Ctrl, Alt or Win and one key)");
                continue;
            }
            idToAction.put(id, e.getKey());
            toRegister.put(id++, hk.get());
        }
        if (toRegister.isEmpty()) {
            return failures;
        }
        CountDownLatch ready = new CountDownLatch(1);
        Map<String, String> threadFailures = new LinkedHashMap<>();
        thread = new Thread(() -> loop(toRegister, idToAction, onAction, ready, threadFailures), "flowcue-hotkeys");
        thread.setDaemon(true);
        thread.start();
        try {
            if (!ready.await(3, TimeUnit.SECONDS)) {
                LOG.warning("Hotkey thread did not start in time");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (threadFailures) {
            failures.putAll(threadFailures);
        }
        return failures;
    }

    private void loop(Map<Integer, HotkeyParser.Hotkey> keys, Map<Integer, String> idToAction, Consumer<String> onAction,
                      CountDownLatch ready, Map<String, String> failures) {
        User32 u = User32.INSTANCE;
        threadId = Kernel32.INSTANCE.GetCurrentThreadId();
        WinUser.MSG msg = new WinUser.MSG();
        u.PeekMessage(msg, null, 0, 0, 0); // force creation of the thread's message queue
        for (Map.Entry<Integer, HotkeyParser.Hotkey> e : keys.entrySet()) {
            HotkeyParser.Hotkey h = e.getValue();
            int mods = MOD_NOREPEAT | (h.ctrl() ? MOD_CONTROL : 0) | (h.alt() ? MOD_ALT : 0)
                    | (h.shift() ? MOD_SHIFT : 0) | (h.win() ? MOD_WIN : 0);
            if (!u.RegisterHotKey(null, e.getKey(), mods, HotkeyParser.virtualKey(h.key()))) {
                synchronized (failures) {
                    failures.put(idToAction.get(e.getKey()), h.display() + " is already used by another app");
                }
            }
        }
        ready.countDown();
        try {
            while (u.GetMessage(msg, null, 0, 0) > 0) {
                if (msg.message == WM_HOTKEY) {
                    String action = idToAction.get(msg.wParam.intValue());
                    if (action != null) {
                        try {
                            onAction.accept(action);
                        } catch (RuntimeException ex) {
                            LOG.warning("Hotkey action failed: " + ex);
                        }
                    }
                }
            }
        } finally {
            for (Integer id : keys.keySet()) {
                u.UnregisterHotKey(null, id);
            }
        }
    }

    @Override
    public synchronized void unregisterAll() {
        if (thread != null && thread.isAlive()) {
            User32.INSTANCE.PostThreadMessage(threadId, WM_QUIT, new WinDef.WPARAM(0), new WinDef.LPARAM(0));
            try {
                thread.join(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        thread = null;
    }
}
