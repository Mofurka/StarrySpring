package irden.space.proxy.plugin.launcher.web.rest.v1.mods;

import java.util.List;


public record ModIndexDto(
        String channel,
        long generatedAt,
        int count,
        long totalSize,
        List<ModEntryDto> files
) {
}
