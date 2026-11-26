package irden.space.proxy.plugin.launcher.services;


public record ModFileInfo(
        String name,
        String md5,
        long size,
        long modifiedAt
) {
}
