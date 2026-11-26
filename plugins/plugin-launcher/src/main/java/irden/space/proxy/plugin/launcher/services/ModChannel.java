package irden.space.proxy.plugin.launcher.services;

import irden.space.proxy.plugin.launcher.exceptions.ModNotFoundException;


public enum ModChannel {
    RELEASE("release"),
    BETA("beta");

    private final String slug;

    ModChannel(String slug) {
        this.slug = slug;
    }

    public static ModChannel fromSlug(String slug) {
        if (slug != null) {
            for (ModChannel channel : values()) {
                if (channel.slug.equalsIgnoreCase(slug)) {
                    return channel;
                }
            }
        }
        throw new ModNotFoundException("Unknown mods channel: " + slug);
    }

    public String slug() {
        return slug;
    }
}
