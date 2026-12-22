package oldpoint.viewpoint;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import viewpoint.platform.KeyBind;
import viewpoint.platform.KeyChord;
import viewpoint.platform.Keys;
import viewpoint.platform.LiveSettings;
import viewpoint.platform.SettingsWindow;

/** Viewpoint's Delete menu mirrors the existing PZ ModOptions values. */
final class SettingsMirror {
    private static final Map<String, LiveSettings.Setting> settings = new LinkedHashMap<>();
    private static final Map<String, Double> applied = new LinkedHashMap<>();
    private static final Map<String, List<KeyChord>> appliedKeys = new LinkedHashMap<>();
    private static Method declareKey;
    private static Method setKey;
    private static Method pageName;
    private record Group(String title, List<String> ids) {}
    private static Method pageBar;
    private static Method card;
    private static String[] tabNames;
    private static List<List<Group>> groups;
    private static int selectedTab;

    private SettingsMirror() {}

    static void toggle(String id, String label, String section, String help, boolean value) {
        if (settings.containsKey(id)) {
            return;
        }
        var setting = LiveSettings.toggle("oldpoint." + id, label, section, value);
        setting.describe(help);
        settings.put(id, setting);
        put(id, value ? 1 : 0);
    }

    static void number(String id, String label, String section, String help,
                       double min, double max, double step, double value) {
        if (settings.containsKey(id)) {
            return;
        }
        var setting = LiveSettings.number("oldpoint." + id, label, section,
                (float) min, (float) max, (float) step, (float) value);
        setting.describe(help);
        settings.put(id, setting);
        put(id, value);
    }

    static void choice(String id, String label, String section, String help,
                       String values, String labels, int value) {
        if (settings.containsKey(id)) {
            return;
        }
        var setting = LiveSettings.choice("oldpoint." + id, label, section,
                values.split("\\t", -1), value);
        setting.shownAs(labels.split("\\t", -1));
        setting.describe(help);
        settings.put(id, setting);
        put(id, value);
    }

    static void key(String id, String label, String section, String help, int value) {
        if (settings.containsKey(id)) {
            return;
        }
        try {
            if (declareKey == null) {
                declareKey = Keys.class.getDeclaredMethod("declare", String.class, String.class,
                        String.class, KeyBind.Kind.class, boolean.class, String.class, String.class);
                declareKey.setAccessible(true);
                setKey = KeyBind.class.getDeclaredMethod("set", List.class);
                setKey.setAccessible(true);
            }
            KeyBind.Kind kind = id.equals("cameraRotationKey") ? KeyBind.Kind.HOLD : KeyBind.Kind.PRESS;
            var setting = (KeyBind) declareKey.invoke(null, "oldpoint." + id, label,
                    section, kind, false, "", help);
            settings.put(id, setting);
            put(id, value);
        } catch (ReflectiveOperationException | RuntimeException error) {
            SettingsSync.disable(error);
        }
    }

    static void put(String id, double value) {
        var setting = settings.get(id);
        if (setting == null || !Double.isFinite(value)) {
            return;
        }
        try {
            if (setting instanceof LiveSettings.Toggle toggle) {
                toggle.set(value != 0);
            } else if (setting instanceof LiveSettings.Number number) {
                number.set((float) value);
            } else if (setting instanceof LiveSettings.Choice choice) {
                choice.set((int) value);
            } else if (setting instanceof KeyBind key) {
                int code = (int) value;
                setKey.invoke(key, code > 0 ? List.of(new KeyChord(code, List.of())) : List.of());
            }
            applied.put(id, get(id));
            if (setting instanceof KeyBind key) appliedKeys.put(id, List.copyOf(key.chords()));
        } catch (ReflectiveOperationException | RuntimeException error) {
            SettingsSync.disable(error);
        }
    }

    static double get(String id) {
        var setting = settings.get(id);
        if (setting instanceof LiveSettings.Toggle toggle) {
            return toggle.get() ? 1 : 0;
        }
        if (setting instanceof LiveSettings.Number number) {
            return number.get();
        }
        if (setting instanceof LiveSettings.Choice choice) {
            return choice.get();
        }
        if (setting instanceof KeyBind key) {
            return key.chords().isEmpty() ? 0 : key.chords().get(0).key();
        }
        return Double.NaN;
    }

    static boolean changed() {
        if (SettingsWindow.shown()) {
            return false;
        }
        for (var entry : applied.entrySet()) {
            if (Double.compare(entry.getValue(), get(entry.getKey())) != 0) {
                return true;
            }
            if (settings.get(entry.getKey()) instanceof KeyBind key
                    && !key.chords().equals(appliedKeys.get(entry.getKey()))) return true;
        }
        return false;
    }

    static void showWhen(String id, String controller, int value) {
        var setting = settings.get(id);
        if (setting != null && settings.containsKey(controller)) {
            setting.shownWhen(() -> Bridge.settingsGet(controller) == value);
        }
    }

    static void tabs(String labels) {
        try {
            Class<?> pages = Class.forName("viewpoint.platform.SettingsPages");
            pageBar = Class.forName("viewpoint.platform.Widgets").getDeclaredMethod(
                    "pages", String.class, String[].class, int.class);
            card = pages.getDeclaredMethod("card", String.class, String.class, Set.class, Map.class, float.class);
            pageBar.setAccessible(true);
            card.setAccessible(true);
            var names = new ArrayList<String>();
            var layout = new ArrayList<List<Group>>();
            for (String tab : labels.split("\r")) {
                String[] rows = tab.split("\n");
                names.add(rows[0]);
                var cards = new ArrayList<Group>();
                for (int i = 1; i < rows.length; i++) {
                    var fields = List.of(rows[i].split("\t"));
                    cards.add(new Group(fields.get(0), fields.subList(1, fields.size())));
                }
                layout.add(cards);
            }
            tabNames = names.toArray(String[]::new);
            groups = layout;
            selectedTab = 0;
        } catch (ReflectiveOperationException | RuntimeException error) {
            SettingsSync.disable(error);
        }
    }

    static boolean drawTabs(Object page, Map<?, ?> byTab, Map<?, ?> byPlace, float width) {
        if (groups == null || groups.isEmpty()) {
            return false;
        }
        try {
            if (pageName == null) {
                pageName = page.getClass().getMethod("name");
                pageName.setAccessible(true);
            }
            if (!"OldPoint".equals(pageName.invoke(page))) {
                return false;
            }
            selectedTab = (int) pageBar.invoke(null, "OldPoint", tabNames, selectedTab);
            for (Group group : groups.get(selectedTab)) {
                String section = "OldPoint/" + tabNames[selectedTab] + "/" + group.title();
                var rows = group.ids().stream().map(settings::get).filter(java.util.Objects::nonNull).toList();
                card.invoke(null, section, group.title(), Set.of(), Map.of(section, rows), width);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException error) {
            SettingsSync.disable(error);
            return false;
        }
    }
}
