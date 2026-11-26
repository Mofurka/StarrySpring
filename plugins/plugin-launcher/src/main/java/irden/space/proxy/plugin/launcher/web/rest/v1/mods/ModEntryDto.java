package irden.space.proxy.plugin.launcher.web.rest.v1.mods;


public record ModEntryDto(
        String name,
        String md5,
        long size,
        long modifiedAt,
        String url
) {
}
