package run.halo.plugin.bilibili.endpoint;

import static org.springframework.web.reactive.function.server.RequestPredicates.GET;
import static org.springframework.web.reactive.function.server.RequestPredicates.POST;
import static org.springframework.web.reactive.function.server.RouterFunctions.route;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;
import run.halo.plugin.bilibili.service.BilibiliService;

@Configuration(proxyBeanMethods = false)
@RequiredArgsConstructor
public class BilibiliEndpoint {

    private final BilibiliService bilibiliService;

    @Bean
    RouterFunction<ServerResponse> bilibiliApiRoutes() {
        return route(GET("/apis/api.bilibili.halo.run/v1alpha1/ups"), this::listRecommendUps)
            .andRoute(GET("/apis/api.bilibili.halo.run/v1alpha1/folders"), this::listFolders)
            .andRoute(GET("/apis/api.bilibili.halo.run/v1alpha1/videos"), this::listVideos)
            .andRoute(GET("/apis/console.api.bilibili.halo.run/v1alpha1/status"), this::getStatus)
            .andRoute(POST("/apis/console.api.bilibili.halo.run/v1alpha1/refresh"), this::refreshCache);
    }

    private Mono<ServerResponse> listRecommendUps(ServerRequest request) {
        return bilibiliService.getRecommendUps()
            .flatMap(ups -> ServerResponse.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(ups));
    }

    private Mono<ServerResponse> listFolders(ServerRequest request) {
        return bilibiliService.getFolders()
            .flatMap(folders -> ServerResponse.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(folders));
    }

    private Mono<ServerResponse> listVideos(ServerRequest request) {
        Long mediaId = parseLong(request.queryParam("mediaId").orElse(null));
        Integer page = parseInt(request.queryParam("page").orElse(null), 1);
        Integer size = parseInt(request.queryParam("size").orElse(null), null);

        return bilibiliService.getVideos(mediaId, page, size)
            .flatMap(result -> ServerResponse.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(result))
            .onErrorResume(ResponseStatusException.class, ex ->
                ServerResponse.status(ex.getStatusCode())
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(Map.of(
                        "error", ex.getReason() != null ? ex.getReason() : "Request denied"
                    ))
            );
    }

    private Mono<ServerResponse> getStatus(ServerRequest request) {
        return Mono.zip(bilibiliService.getProperties(), bilibiliService.getFolders(), bilibiliService.getRecommendUps())
            .flatMap(tuple -> {
                var props = tuple.getT1();
                var folders = tuple.getT2();
                var ups = tuple.getT3();
                Map<String, Object> status = new LinkedHashMap<>();
                status.put("uidConfigured", !props.getUid().isEmpty());
                status.put("sessdataConfigured", !props.getSessdata().isEmpty());
                status.put("recommendUpCount", ups.size());
                status.put("folderCount", folders.size());
                status.put("lastError", bilibiliService.getLastErrorMessage());
                return ServerResponse.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(status);
            });
    }

    private Mono<ServerResponse> refreshCache(ServerRequest request) {
        bilibiliService.clearCache();
        return Mono.zip(bilibiliService.getFolders(), bilibiliService.getRecommendUps())
            .flatMap(tuple -> ServerResponse.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of(
                    "refreshed", true,
                    "folderCount", tuple.getT1().size(),
                    "recommendUpCount", tuple.getT2().size(),
                    "lastError", bilibiliService.getLastErrorMessage()
                )));
    }

    private Long parseLong(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer parseInt(String raw, Integer defaultValue) {
        if (raw == null || raw.isBlank()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }
}
