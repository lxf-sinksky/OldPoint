package oldpoint.viewpoint;

/** Run without the VP JAR to exercise the actual linkage failure in the bridge. */
public final class SettingsSyncTest {
    public static void main(String[] args) {
        if (!Bridge.settingsAvailable()) throw new AssertionError("Disabled before first use");
        Bridge.settingsToggle("test", "Test", "OldPoint", "", true);
        if (Bridge.settingsAvailable()) throw new AssertionError("Missing VP did not disable sync");
        for (int i = 0; i < 1000; i++) {
            SettingsSync.run(() -> { throw new AssertionError("Retried disabled settings"); });
            if (Bridge.settingsChanged() || !Double.isNaN(Bridge.settingsGet("test"))) {
                throw new AssertionError("Unexpected menu value");
            }
        }
        System.out.println("PASS missing VP stops menu calls");
    }
}
