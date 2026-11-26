package irden.space.proxy.plugin.launcher.web.rest.v1.mods;

import irden.space.proxy.plugin.launcher.services.ModChannel;
import irden.space.proxy.plugin.launcher.services.ModFile;
import irden.space.proxy.plugin.launcher.services.ModFileInfo;
import irden.space.proxy.plugin.launcher.services.ModsIndexService;
import irden.space.proxy.plugin.launcher.web.rest.v1.constants.RestRoutes;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.List;


@RestController
@RequestMapping(RestRoutes.ModsV1.PUBLIC)
@RequiredArgsConstructor
public class PublicModsController {

    public static final String MD5_HEADER = "X-Mod-MD5";

    private final ModsIndexService modsIndexService;

    @GetMapping(produces = MediaType.APPLICATION_JSON_VALUE)
    public ModIndexDto releaseIndex() {
        return index(ModChannel.RELEASE.slug());
    }

    @GetMapping(path = RestRoutes.ModsV1.CHANNEL_PATH, produces = MediaType.APPLICATION_JSON_VALUE)
    public ModIndexDto index(@PathVariable(RestRoutes.ModsV1.CHANNEL) String channel) {
        ModChannel modChannel = ModChannel.fromSlug(channel);
        List<ModFileInfo> mods = modsIndexService.listMods(modChannel);

        List<ModEntryDto> files = mods.stream()
                .map(mod -> new ModEntryDto(
                        mod.name(),
                        mod.md5(),
                        mod.size(),
                        mod.modifiedAt(),
                        downloadUrl(modChannel, mod.name())
                ))
                .toList();

        long totalSize = mods.stream().mapToLong(ModFileInfo::size).sum();

        return new ModIndexDto(
                modChannel.slug(),
                System.currentTimeMillis(),
                files.size(),
                totalSize,
                files
        );
    }

    @GetMapping(RestRoutes.ModsV1.FILE_PATH)
    public ResponseEntity<Resource> download(
            @PathVariable(RestRoutes.ModsV1.CHANNEL) String channel,
            @PathVariable(RestRoutes.ModsV1.FILE_NAME) String fileName
    ) {
        ModFile mod = modsIndexService.resolveMod(ModChannel.fromSlug(channel), fileName);
        ModFileInfo info = mod.info();

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(info.size())
                .eTag("\"" + info.md5() + "\"")
                .lastModified(info.modifiedAt())
                .header(HttpHeaders.ACCEPT_RANGES, "bytes")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(info.name(), StandardCharsets.UTF_8)
                        .build()
                        .toString())
                .header(MD5_HEADER, info.md5())
                .body(new FileSystemResource(mod.path()));
    }

    private String downloadUrl(ModChannel channel, String fileName) {
        return RestRoutes.ModsV1.PUBLIC
                + "/" + channel.slug()
                + "/" + UriUtils.encodePathSegment(fileName, StandardCharsets.UTF_8);
    }
}
