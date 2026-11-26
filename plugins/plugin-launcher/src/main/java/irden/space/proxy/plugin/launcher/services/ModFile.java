package irden.space.proxy.plugin.launcher.services;

import java.nio.file.Path;


public record ModFile(
        Path path,
        ModFileInfo info
) {
}
