package ecmwf.ecpds.master.plugin.http.spring;

import java.util.List;
import java.util.function.Predicate;

/** Administrative categories share the existing resource URLs and permissions. */
public final class AdminNavigation {
    public enum Category {
        TOOLS("tools", "Administrative Tools", "bi-tools",
                List.of("requeue", "schedulertraffic", "networkweather", "upload", "filter", "feedback", "purge")),
        CONFIGURATION("configuration", "System Configuration", "bi-gear",
                List.of("metafields", "storagepolicies", "certificates", "criticalpassword", "origin",
                        "productdescriptions", "productmessages", "monitoringcolors", "eventrouting", "systemmessages",
                        "logincontent"));

        private final String id;
        private final String title;
        private final String icon;
        private final List<String> pages;

        Category(String id, String title, String icon, List<String> pages) {
            this.id = id;
            this.title = title;
            this.icon = icon;
            this.pages = pages;
        }

        public String id() {
            return id;
        }

        public String title() {
            return title;
        }

        public String icon() {
            return icon;
        }

        public List<String> pages() {
            return pages;
        }

        public String href(String base) {
            return base + "?category=" + id;
        }
    }

    private AdminNavigation() {
    }

    public static Category selected(String id) {
        for (var category : Category.values())
            if (category.id().equals(id))
                return category;
        return null;
    }

    public static Category forPath(String path, String base) {
        if (path == null || base == null || base.isEmpty() || !path.startsWith(base + "/"))
            return null;
        var page = path.substring(base.length() + 1).split("/", 2)[0];
        for (var category : Category.values())
            if (category.pages().contains(page))
                return category;
        return null;
    }

    public static boolean visible(Category category, String base, String feedbackBase, Predicate<String> access) {
        if (base == null || base.isEmpty() || !access.test(base))
            return false;
        return category.pages().stream().anyMatch(page -> {
            var path = page.equals("feedback") ? feedbackBase : base + "/" + page;
            return path != null && !path.isEmpty() && access.test(path);
        });
    }
}
